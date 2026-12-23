/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.repository

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import io.github.nizarcan.odea.database.CacheDatabase
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.database.dao.AudiobookDao
import io.github.nizarcan.odea.database.mapper.toDomainProgress
import io.github.nizarcan.odea.database.mapper.toProgressEntity
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.model.DomainBookProgress
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Book level listening progress coming from the server's [io.github.nizarcan.odea.domain.server.ProgressServer]
 * capability.
 *
 * Keeps a small in-memory cache so playback can resume from the last known position while offline,
 * and mirrors unfinished progress into `AlbumEntity.lastPlayedAt` so the local "Recently played"
 * query behaves as a continue-listening shelf.
 */
class ProgressRepository(
	private val database: CacheDatabase,
	private val albumDao: AlbumDao,
	private val audiobookDao: AudiobookDao,
	private val sessionManager: SessionManager
) {
	private val cache = MutableStateFlow<Map<String, DomainBookProgress>>(emptyMap())
	private val refreshMutex = Mutex()
	@Volatile
	private var lastRefreshMs = 0L

	fun cached(albumId: String): DomainBookProgress? = cache.value[albumId]

	fun remember(progress: DomainBookProgress) {
		cache.update { it + (progress.albumId to progress) }
	}

	/**
	 * Updates local cache and database for a single book without pulling the whole library's
	 * progress from the server.
	 */
	suspend fun updateLocalProgress(progress: DomainBookProgress) {
		remember(progress)
		refreshMutex.withLock {
			database.useWriterConnection { transactor ->
				transactor.immediateTransaction {
					audiobookDao.upsertProgress(progress.toProgressEntity())
					albumDao.setAlbumLastPlayedAt(
						albumId = progress.albumId,
						lastPlayedAt = if (progress.isFinished) null else progress.lastUpdate
					)
				}
			}
		}
	}

	/**
	 * Fast single progress lookup used before starting a book. Falls back to the last locally known
	 * position when the server does not answer within [timeout].
	 */
	suspend fun getProgress(
		albumId: String,
		timeout: Duration = 2.seconds
	): DomainBookProgress? {
		val fallback = cached(albumId)
			?: audiobookDao.getProgress(albumId)?.toDomainProgress()?.also(::remember)
		val server = sessionManager.progress ?: return fallback

		val result = withTimeoutOrNull(timeout) {
			runCatching { server.getProgress(albumId) }
		}

		return when {
			result == null -> fallback
			result.isSuccess -> result.getOrNull()?.also(::remember) ?: fallback
			else -> fallback
		}
	}

	/**
	 * Fetches all progress entries and updates the cache and the local album `lastPlayedAt` values.
	 * Only books with unfinished progress are exposed as recently played.
	 */
	suspend fun refreshFromServer(minIntervalMs: Long = 0L): Boolean {
		val server = sessionManager.progress ?: return false
		val nowMs = android.os.SystemClock.elapsedRealtime()
		if (minIntervalMs > 0L && nowMs - lastRefreshMs < minIntervalMs) {
			return false
		}

		val all = runCatching { server.getAllProgress() }.getOrNull() ?: return false

		refreshMutex.withLock {
			lastRefreshMs = android.os.SystemClock.elapsedRealtime()
			val previous = cache.value
			val next = all.associateBy { it.albumId }
			cache.value = next

			database.useWriterConnection { transactor ->
				transactor.immediateTransaction {
					applyLastPlayedAtLocked(previous, next, all)
					applyProgressLocked(all)
				}
			}
		}
		return true
	}

	/**
	 * Mirrors server progress into the audiobook progress table used by the book screens.
	 */
	suspend fun applyProgress(progressList: List<DomainBookProgress>) {
		database.useWriterConnection { transactor ->
			transactor.immediateTransaction {
				applyProgressLocked(progressList)
			}
		}
	}

	private suspend fun applyProgressLocked(progressList: List<DomainBookProgress>) {
		if (progressList.isEmpty()) {
			audiobookDao.clearProgress()
			return
		}

		audiobookDao.upsertProgress(progressList.map { it.toProgressEntity() })
		audiobookDao.deleteProgressNotIn(progressList.map { it.albumId })
	}

	/**
	 * Mirrors server progress into the local album rows. Finished books are removed from the
	 * continue-listening shelf (their `lastPlayedAt` is cleared).
	 */
	suspend fun applyLastPlayedAt(progressList: List<DomainBookProgress>) {
		database.useWriterConnection { transactor ->
			transactor.immediateTransaction {
				applyLastPlayedAtLocked(emptyMap(), progressList.associateBy { it.albumId }, progressList)
			}
		}
	}

	private suspend fun applyLastPlayedAtLocked(
		previous: Map<String, DomainBookProgress>,
		next: Map<String, DomainBookProgress>,
		progressList: List<DomainBookProgress>
	) {
		if (previous.isEmpty()) {
			albumDao.clearLastPlayedAt()
			progressList
				.filterNot { it.isFinished }
				.forEach { progress ->
					albumDao.setAlbumLastPlayedAt(progress.albumId, progress.lastUpdate)
				}
			return
		}

		// Only update albums whose lastPlayedAt actually changed
		for ((albumId, prev) in previous) {
			val cur = next[albumId]
			if (!prev.isFinished && (cur == null || cur.isFinished)) {
				albumDao.setAlbumLastPlayedAt(albumId, null)
			}
		}
		for (progress in progressList) {
			if (progress.isFinished) continue
			val prev = previous[progress.albumId]
			if (prev == null || prev.isFinished || prev.lastUpdate != progress.lastUpdate) {
				albumDao.setAlbumLastPlayedAt(progress.albumId, progress.lastUpdate)
			}
		}
	}
}
