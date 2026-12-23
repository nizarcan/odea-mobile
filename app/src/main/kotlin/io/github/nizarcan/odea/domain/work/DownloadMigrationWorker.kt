/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.work

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.accounts.AccountSessions
import io.github.nizarcan.odea.database.dao.DownloadDao
import io.github.nizarcan.odea.database.entity.DownloadEntity
import io.github.nizarcan.odea.database.entity.DownloadStatus
import io.github.nizarcan.odea.domain.manager.runtime.NotificationIds
import io.github.nizarcan.odea.domain.manager.runtime.NotificationManager
import io.github.nizarcan.odea.domain.manager.runtime.StorageManager
import io.github.nizarcan.odea.domain.model.settings.DownloadStorage
import io.github.nizarcan.odea.domain.repository.SongRepository
import io.github.nizarcan.odea.util.Logger
import java.io.File

class DownloadMigrationWorker(
	context: Context,
	params: WorkerParameters,
	private val sessions: AccountSessions,
	private val notificationManager: NotificationManager
) : CoroutineWorker(context, params) {

	private val downloadDao: DownloadDao
		get() = sessions.current.value.scope.get()

	override suspend fun doWork(): Result {
		if (!inputData.isForCurrentAccount(sessions)) return Result.success()

		val storageManager = sessions.current.value.scope.get<StorageManager>()
		val songRepository = sessions.current.value.scope.get<SongRepository>()
		val storage = inputData.getString(WorkKeys.STORAGE)
			?.let { runCatching { DownloadStorage.valueOf(it) }.getOrNull() }
			?: return Result.failure()

		val targetDir = storageManager.getDownloadDirFor(storage)
		if (targetDir == null) {
			Logger.e(
				"DownloadMigrationWorker",
				"cannot move downloads: $storage is not available"
			)
			return Result.failure()
		}

		val downloads = downloadDao.getDownloadsByStatus(DownloadStatus.DOWNLOADED)
			.filter { it.filePath != null }

		return try {
			setForeground(createForegroundInfo(0, downloads.size))
			var lastForegroundUpdateMs = SystemClock.elapsedRealtime()

			val songsById = songRepository
				.getSongsByIds(downloads.map { it.songId })
				.associateBy { it.id }

			val pendingInserts = mutableListOf<DownloadEntity>()
			val pendingDeletes = mutableListOf<String>()
			var completed = 0

			suspend fun flushDb() {
				if (pendingDeletes.isNotEmpty()) {
					downloadDao.deleteDownloads(pendingDeletes)
					pendingDeletes.clear()
				}
				if (pendingInserts.isNotEmpty()) {
					downloadDao.insertDownloads(pendingInserts)
					pendingInserts.clear()
				}
			}

			downloads.forEach { download ->
				val sourcePath = download.filePath ?: return@forEach
				val song = songsById[download.songId] ?: return@forEach

				val targetPath = storageManager.getDownloadPath(song.id, song.albumId)
				var mutated = false
				if (sourcePath != targetPath) {
					if (!File(sourcePath).exists()) {
						pendingDeletes += download.songId
						mutated = true
					} else if (storageManager.moveFile(sourcePath, targetPath)) {
						pendingInserts += DownloadEntity(
							songId = download.songId,
							status = DownloadStatus.DOWNLOADED,
							progress = 1f,
							filePath = targetPath,
							fileSize = download.fileSize,
							isOriginal = download.isOriginal,
							mimeType = download.mimeType
						)
						mutated = true
					} else {
						Logger.e(
							"DownloadMigrationWorker",
							"failed to move ${download.songId} to $targetPath"
						)
					}
				}

				if (pendingInserts.size + pendingDeletes.size >= DB_BATCH_SIZE) {
					flushDb()
				}

				completed++
				val now = SystemClock.elapsedRealtime()
				val isLast = completed == downloads.size
				if (isLast || (mutated && now - lastForegroundUpdateMs >= FOREGROUND_UPDATE_INTERVAL_MS)) {
					lastForegroundUpdateMs = now
					updateForeground(completed, downloads.size)
				}
			}

			flushDb()
			notificationManager.cancelNotification(NotificationIds.DOWNLOAD_MIGRATION)
			Result.success()
		} catch (e: CancellationException) {
			notificationManager.cancelNotification(NotificationIds.DOWNLOAD_MIGRATION)
			throw e
		} catch (e: Exception) {
			Logger.e("DownloadMigrationWorker", "download migration failed", e)
			notificationManager.cancelNotification(NotificationIds.DOWNLOAD_MIGRATION)
			Result.failure()
		}
	}

	private suspend fun updateForeground(completed: Int, total: Int) {
		setProgress(
			workDataOf(
				WorkKeys.COMPLETED to completed,
				WorkKeys.TOTAL to total,
				WorkKeys.PROGRESS to if (total <= 0) 0f else completed.toFloat() / total
			)
		)
		setForeground(createForegroundInfo(completed, total))
	}

	private fun createForegroundInfo(completed: Int, total: Int): ForegroundInfo {
		val progress = if (total <= 0) 0f else completed.toFloat() / total.toFloat()
		val message = if (total <= 0) {
			applicationContext.getString(R.string.info_status_moving_downloads)
		} else {
			"$completed / $total"
		}

		val title = applicationContext.getString(R.string.info_status_moving_downloads)
		val notification = notificationManager.createProgressNotification(
			id = NotificationIds.DOWNLOAD_MIGRATION,
			title = "$title (${(progress * 100).toInt()}%)",
			message = message,
			progress = progress,
			indeterminate = total <= 0
		)

		return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			ForegroundInfo(
				NotificationIds.DOWNLOAD_MIGRATION,
				notification,
				ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
			)
		} else {
			ForegroundInfo(NotificationIds.DOWNLOAD_MIGRATION, notification)
		}
	}

	override suspend fun getForegroundInfo(): ForegroundInfo {
		val total = downloadDao.countDownloadsByStatus(DownloadStatus.DOWNLOADED)
		return createForegroundInfo(0, total)
	}

	private companion object {
		const val DB_BATCH_SIZE = 50
		const val FOREGROUND_UPDATE_INTERVAL_MS = 500L
	}
}
