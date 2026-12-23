/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.work

import android.content.Context
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
import android.os.Build
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.accounts.AccountSessions
import io.github.nizarcan.odea.database.dao.DownloadDao
import io.github.nizarcan.odea.database.entity.DownloadEntity
import io.github.nizarcan.odea.database.entity.DownloadStatus
import io.github.nizarcan.odea.domain.download.DownloadCancelledException
import io.github.nizarcan.odea.domain.download.DownloadProcessor
import io.github.nizarcan.odea.domain.manager.runtime.NotificationIds
import io.github.nizarcan.odea.domain.manager.runtime.NotificationManager
import io.github.nizarcan.odea.domain.manager.session.DownloadManager
import io.github.nizarcan.odea.util.Logger

class DownloadWorker(
	context: Context,
	params: WorkerParameters,
	private val sessions: AccountSessions,
	private val notificationManager: NotificationManager
) : CoroutineWorker(context, params) {
	private val concurrency = 4
	private val progressMutex = Mutex()
	private var lastForegroundUpdateMs = 0L

	private val downloadDao: DownloadDao
		get() = sessions.current.value.scope.get()

	private val downloadManager: DownloadManager
		get() = sessions.current.value.scope.get()

	override suspend fun doWork(): Result {
		if (!inputData.isForCurrentAccount(sessions)) return Result.success()

		val downloadProcessor = sessions.current.value.scope.get<DownloadProcessor>()

		return try {
			var downloaded = 0
			var failed = 0

			while (true) {
				val queued = downloadDao.getDownloadsByStatus(DownloadStatus.DOWNLOADING)
				if (queued.isEmpty()) break

				val batch = processBatch(queued, downloadProcessor)

				downloaded += batch.first
				failed += batch.second
			}

			Logger.i(
				"DownloadWorker",
				"download queue finished: $downloaded downloaded, $failed failed"
			)
			Result.success()
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			Logger.e("DownloadWorker", "download queue failed", e)
			if (runAttemptCount < 3) {
				Result.retry()
			} else {
				try {
					downloadDao.getDownloadsByStatus(DownloadStatus.DOWNLOADING)
						.forEach { download ->
							downloadDao.insertDownload(
								DownloadEntity(
									download.songId,
									DownloadStatus.FAILED,
									0f
								)
							)
						}
				} catch (e: CancellationException) {
					throw e
				} catch (e: Exception) {
					Logger.e("DownloadWorker", "could not mark queued downloads failed", e)
				}

				Result.failure()
			}
		}
	}

	private suspend fun processBatch(
		queued: List<DownloadEntity>,
		downloadProcessor: DownloadProcessor
	): Pair<Int, Int> {
		val total = queued.size
		var completed = 0
		var failed = 0
		lastForegroundUpdateMs = SystemClock.elapsedRealtime()

		setForeground(createForegroundInfo(0, total))

		val queue = Channel<DownloadEntity>(Channel.UNLIMITED)
		queued.forEach { queue.trySend(it) }
		queue.close()

		coroutineScope {
			val workers = List(concurrency) {
				launch {
					for ((songId) in queue) {
						try {
							downloadProcessor.download(songId) { progress ->
								downloadManager.updateActiveProgress(songId, progress)
							}

							progressMutex.withLock {
								completed++
								updateForeground(completed, total)
							}
						} catch (_: DownloadCancelledException) {
							progressMutex.withLock {
								completed++
								updateForeground(completed, total)
							}
						} catch (e: CancellationException) {
							throw e
						} catch (e: Exception) {
							Logger.e(
								"DownloadWorker",
								"failed to download $songId",
								e
							)

							val current = downloadDao.getDownloadById(songId)
							val markedFailed = current?.status == DownloadStatus.DOWNLOADING

							if (markedFailed) {
								downloadDao.insertDownload(
									DownloadEntity(
										songId,
										DownloadStatus.FAILED,
										0f
									)
								)
							}

							progressMutex.withLock {
								completed++
								if (markedFailed) failed++
								updateForeground(completed, total)
							}
						} finally {
							downloadManager.clearActiveProgress(songId)
						}
					}
				}
			}

			workers.joinAll()
		}

		return completed to failed
	}

	private suspend fun updateForeground(completed: Int, total: Int) {
		if (total <= 0) return

		val now = SystemClock.elapsedRealtime()
		if (completed < total && now - lastForegroundUpdateMs < FOREGROUND_UPDATE_INTERVAL_MS) {
			return
		}
		lastForegroundUpdateMs = now

		val progress = completed.toFloat() / total.toFloat()

		setProgress(
			workDataOf(
				WorkKeys.COMPLETED to completed,
				WorkKeys.TOTAL to total,
				WorkKeys.PROGRESS to progress
			)
		)
		setForeground(createForegroundInfo(completed, total))
	}

	private companion object {
		const val FOREGROUND_UPDATE_INTERVAL_MS = 500L
	}

	private fun createForegroundInfo(completed: Int, total: Int): ForegroundInfo {
		val progress = if (total <= 0) 0f else completed.toFloat() / total.toFloat()
		val message = if (total <= 0) {
			applicationContext.getString(R.string.info_status_downloading)
		} else {
			"$completed / $total"
		}

		val title = applicationContext.getString(R.string.info_status_downloading)
		val notification = notificationManager.createProgressNotification(
			id = NotificationIds.DOWNLOAD_LIBRARY,
			title = "$title (${(progress * 100).toInt()}%)",
			message = message,
			progress = progress,
			indeterminate = total <= 0
		)

		return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			ForegroundInfo(
				NotificationIds.DOWNLOAD_LIBRARY,
				notification,
				FOREGROUND_SERVICE_TYPE_DATA_SYNC
			)
		} else {
			ForegroundInfo(NotificationIds.DOWNLOAD_LIBRARY, notification)
		}
	}

	override suspend fun getForegroundInfo(): ForegroundInfo {
		val total = downloadDao.countDownloadsByStatus(DownloadStatus.DOWNLOADING)
		return createForegroundInfo(0, total)
	}
}
