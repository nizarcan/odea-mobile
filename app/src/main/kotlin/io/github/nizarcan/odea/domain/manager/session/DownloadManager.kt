/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.database.dao.DownloadDao
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.manager.session.signedInTransitions
import io.github.nizarcan.odea.database.dao.SongDao
import io.github.nizarcan.odea.database.entity.DownloadEntity
import io.github.nizarcan.odea.database.entity.DownloadStatus
import io.github.nizarcan.odea.domain.manager.runtime.NotificationIds
import io.github.nizarcan.odea.domain.manager.runtime.NotificationManager
import io.github.nizarcan.odea.domain.manager.runtime.StorageManager
import io.github.nizarcan.odea.domain.model.settings.DownloadStorage
import io.github.nizarcan.odea.util.Logger
import io.github.nizarcan.odea.domain.work.DownloadMigrationWorker
import io.github.nizarcan.odea.domain.work.DownloadWorker
import io.github.nizarcan.odea.domain.work.WorkKeys
import io.github.nizarcan.odea.domain.work.WorkNames
import java.io.File
import java.util.concurrent.TimeUnit

class DownloadManager(
	private val downloadDao: DownloadDao,
	private val songDao: SongDao,
	private val storageManager: StorageManager,
	private val notificationManager: NotificationManager,
	private val sessionManager: SessionManager,
	context: Context,
	accountSession: AccountSession
) : AutoCloseable {
	private val accountId = accountSession.accountId.orEmpty()
	private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
	private val workManager = WorkManager.getInstance(context)

	private val activeProgress = MutableStateFlow<Map<String, Float>>(emptyMap())

	val downloadsBySongId: StateFlow<Map<String, DownloadEntity>> = combine(
		downloadDao.getAllDownloads().distinctUntilChanged(),
		activeProgress
	) { downloads, progressMap ->
		buildMap(downloads.size) {
			for (entity in downloads) {
				val liveProgress = if (entity.status == DownloadStatus.DOWNLOADING) {
					progressMap[entity.songId]
				} else {
					null
				}
				put(
					entity.songId,
					if (liveProgress != null && liveProgress != entity.progress) {
						entity.copy(progress = liveProgress)
					} else {
						entity
					}
				)
			}
		}
	}
		.flowOn(Dispatchers.Default)
		.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

	val allDownloads: StateFlow<ImmutableList<DownloadEntity>> = downloadsBySongId
		.map { it.values.toImmutableList() }
		.flowOn(Dispatchers.Default)
		.stateIn(scope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

	val downloadCount = downloadDao.getDownloadsCount().distinctUntilChanged()
	val downloadSize = downloadDao.getTotalDownloadedSizeFlow().distinctUntilChanged()

	val downloadedSongs: StateFlow<Map<String, String>>
		field = MutableStateFlow(emptyMap())

	val isDownloadingLibrary: StateFlow<Boolean>
		field = MutableStateFlow(false)

	val libraryDownloadProgress: StateFlow<Float>
		field = MutableStateFlow(0f)

	init {
		scope.launch {
			downloadDao.getDownloadedEntitiesFlow()
				.distinctUntilChanged()
				.collectLatest { downloads ->
					downloadedSongs.value = downloads
						.associate { it.songId to it.filePath!! }
				}
		}

		scope.launch {
			workManager.getWorkInfosForUniqueWorkFlow(WorkNames.DOWNLOAD_QUEUE)
				.collectLatest { infos ->
					val running = infos.lastOrNull { it.state == WorkInfo.State.RUNNING }
					val pending = infos.any {
						it.state == WorkInfo.State.ENQUEUED ||
							it.state == WorkInfo.State.BLOCKED
					}

					if (running != null) {
						libraryDownloadProgress.value = running.progress
							.getFloat(WorkKeys.PROGRESS, 0f)
					} else if (!pending && infos.isNotEmpty()) {
						isDownloadingLibrary.value = false
						libraryDownloadProgress.value = 0f
					}
				}
		}

		scope.launch {
			sessionManager.sessionState
				.signedInTransitions()
				.collect {
					if (downloadDao.getDownloadsByStatus(DownloadStatus.DOWNLOADING).isNotEmpty()) {
						enqueueWorker()
					}
				}
		}
	}

	override fun close() {
		scope.cancel()
	}

	fun updateActiveProgress(songId: String, progress: Float) {
		activeProgress.update { current ->
			if (current[songId] == progress) current else current + (songId to progress)
		}
	}

	fun clearActiveProgress(songId: String) {
		activeProgress.update { current ->
			if (songId in current) current - songId else current
		}
	}

	suspend fun getDownloadedFilePath(songId: String): String? {
		return downloadedSongs.value[songId] ?: downloadDao.getDownloadById(songId)?.filePath
	}

	fun getCoverArtFile(coverArtId: String): File? {
		return storageManager.getCoverArtFile(coverArtId)
	}

	fun downloadSong(songId: String) {
		scope.launch {
			enqueueSongs(listOf(songId))
		}
	}

	suspend fun downloadCollection(collection: List<String>) {
		enqueueSongs(collection)
	}

	fun downloadEntireLibrary() {
		if (isDownloadingLibrary.value) return

		isDownloadingLibrary.value = true
		libraryDownloadProgress.value = 0f

		scope.launch {
			try {
				val ids = songDao.getAllSongIds()

				if (ids.isEmpty()) {
					isDownloadingLibrary.value = false
					libraryDownloadProgress.value = 1f
					return@launch
				}

				if (enqueueSongs(ids) == 0) {
					isDownloadingLibrary.value = false
					libraryDownloadProgress.value = 1f
				}
			} catch (e: Exception) {
				Logger.e("DownloadManager", "Failed to queue library download", e)
				isDownloadingLibrary.value = false
				libraryDownloadProgress.value = 0f
			}
		}
	}

	private suspend fun enqueueSongs(songIds: List<String>): Int {
		if (songIds.isEmpty()) return 0

		val distinctIds = songIds.distinct()
		val existing = distinctIds
			.chunked(SQL_CHUNK_SIZE)
			.flatMapTo(HashSet()) { chunk ->
				downloadDao.getActiveOrCompletedDownloadIds(chunk)
			}

		val newIds = distinctIds.filter { it !in existing }

		if (newIds.isEmpty()) return 0

		newIds.chunked(SQL_CHUNK_SIZE).forEach { chunk ->
			downloadDao.insertDownloads(
				chunk.map { DownloadEntity(it, DownloadStatus.DOWNLOADING, 0f) }
			)
		}

		enqueueWorker()
		return newIds.size
	}

	private fun enqueueWorker() {
		val request = OneTimeWorkRequestBuilder<DownloadWorker>()
			.setInputData(workDataOf(WorkKeys.ACCOUNT_ID to accountId))
			.setConstraints(
				Constraints.Builder()
					.setRequiredNetworkType(NetworkType.CONNECTED)
					.build()
			)
			.setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
			.addTag(WorkNames.DOWNLOAD_TAG)
			.build()

		workManager.enqueueUniqueWork(
			WorkNames.DOWNLOAD_QUEUE,
			ExistingWorkPolicy.APPEND_OR_REPLACE,
			request
		)
	}

	fun cancelAllActiveDownloads() {
		isDownloadingLibrary.value = false
		libraryDownloadProgress.value = 0f

		scope.launch {
			cancelActiveDownloadsInternal()
		}
	}

	/** Cancels queued downloads and waits for the work manager before an account switch. */
	suspend fun cancelAllActiveDownloadsAndWait() {
		isDownloadingLibrary.value = false
		libraryDownloadProgress.value = 0f
		cancelActiveDownloadsInternal()
	}

	private suspend fun cancelActiveDownloadsInternal() {
		workManager.cancelUniqueWork(WorkNames.DOWNLOAD_QUEUE).await()
		activeProgress.value = emptyMap()
		downloadDao.deleteDownloadsByStatus(DownloadStatus.DOWNLOADING)
		storageManager.clearTempDownloads()
		notificationManager.cancelNotification(NotificationIds.DOWNLOAD_LIBRARY)
	}

	fun cancelDownload(songId: String) {
		cancelCollectionDownload(listOf(songId))
	}

	fun cancelCollectionDownload(songIds: Collection<String>) {
		val ids = songIds.distinct()
		if (ids.isEmpty()) return

		scope.launch {
			val existing = ids.chunked(SQL_CHUNK_SIZE).flatMap { downloadDao.getDownloadsByIds(it) }
			val toDelete = mutableListOf<String>()
			val failedIds = mutableListOf<String>()

			for (download in existing) {
				when (download.status) {
					DownloadStatus.DOWNLOADING -> toDelete += download.songId
					DownloadStatus.FAILED -> {
						toDelete += download.songId
						failedIds += download.songId
					}
					else -> Unit
				}
			}

			if (toDelete.isEmpty()) return@launch

			activeProgress.update { current -> current - toDelete.toSet() }
			toDelete.chunked(SQL_CHUNK_SIZE).forEach { chunk ->
				downloadDao.deleteDownloads(chunk)
			}

			if (failedIds.isNotEmpty()) {
				val songsById = failedIds.chunked(SQL_CHUNK_SIZE)
					.flatMap { songDao.getSongsByIds(it) }
					.associateBy { it.songId }
				failedIds.forEach { id ->
					storageManager.deleteSongFiles(id, songsById[id]?.belongsToAlbumId)
				}
			}
		}
	}

	fun deleteDownload(songId: String) {
		deleteDownloadedCollection(listOf(songId))
	}

	fun deleteDownloadedCollection(songIds: Collection<String>) {
		val ids = songIds.distinct()
		if (ids.isEmpty()) return

		scope.launch {
			val existingById = ids.chunked(SQL_CHUNK_SIZE)
				.flatMap { downloadDao.getDownloadsByIds(it) }
				.associateBy { it.songId }
			val songsById = ids.chunked(SQL_CHUNK_SIZE)
				.flatMap { songDao.getSongsByIds(it) }
				.associateBy { it.songId }

			activeProgress.update { current -> current - ids.toSet() }
			ids.chunked(SQL_CHUNK_SIZE).forEach { chunk ->
				downloadDao.deleteDownloads(chunk)
			}

			val candidateCoverArtIds = mutableSetOf<String>()
			for (id in ids) {
				val existing = existingById[id]
				val song = songsById[id]
				val filePath = existing?.filePath
				if (filePath != null) {
					storageManager.deleteFile(filePath)
					storageManager.deleteTempFile(filePath)
				} else {
					storageManager.deleteSongFiles(id, song?.belongsToAlbumId)
				}
				if (existing != null) {
					song?.coverArtId?.let(candidateCoverArtIds::add)
				}
			}

			for (coverArtId in candidateCoverArtIds) {
				if (downloadDao.countDownloadedSongsWithCoverArt(coverArtId) == 0) {
					storageManager.deleteCoverArt(coverArtId)
				}
			}
		}
	}

	fun getCollectionDownloadStatus(songIds: List<String>): Flow<DownloadStatus> {
		if (songIds.isEmpty()) return flowOf(DownloadStatus.NOT_DOWNLOADED)
		return downloadsBySongId.map { downloadsMap ->
			var downloadedCount = 0
			var hasDownloading = false
			var hasFailed = false

			for (id in songIds) {
				when (downloadsMap[id]?.status) {
					DownloadStatus.DOWNLOADING -> hasDownloading = true
					DownloadStatus.FAILED -> hasFailed = true
					DownloadStatus.DOWNLOADED -> downloadedCount++
					else -> Unit
				}
			}

			when {
				hasDownloading -> DownloadStatus.DOWNLOADING
				hasFailed -> DownloadStatus.FAILED
				downloadedCount == songIds.size -> DownloadStatus.DOWNLOADED
				else -> DownloadStatus.NOT_DOWNLOADED
			}
		}.distinctUntilChanged()
	}

	fun clearAllDownloads() {
		isDownloadingLibrary.value = false
		libraryDownloadProgress.value = 0f

		scope.launch {
			cancelActiveDownloadsInternal()
			storageManager.clearDownloads()
			storageManager.clearCoverArts()
			downloadDao.clearAllDownloads()
			Logger.i("DownloadManager", "cleared all downloads")
		}
	}

	fun migrateDownloads(target: DownloadStorage) {
		scope.launch {
			val request = OneTimeWorkRequestBuilder<DownloadMigrationWorker>()
				.setInputData(
					workDataOf(
						WorkKeys.ACCOUNT_ID to accountId,
						WorkKeys.STORAGE to target.name
					)
				)
				.addTag(WorkNames.DOWNLOAD_TAG)
				.build()

			workManager.enqueueUniqueWork(
				WorkNames.DOWNLOAD_MIGRATION,
				ExistingWorkPolicy.REPLACE,
				request
			)

			Logger.i("DownloadManager", "started download migration to $target")
		}
	}

	private companion object {
		const val SQL_CHUNK_SIZE = 500
	}
}
