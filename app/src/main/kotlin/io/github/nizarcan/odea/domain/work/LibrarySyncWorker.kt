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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.accounts.AccountSessions
import io.github.nizarcan.odea.domain.manager.runtime.NotificationIds
import io.github.nizarcan.odea.domain.manager.runtime.NotificationManager
import io.github.nizarcan.odea.domain.sync.SyncCoordinator
import io.github.nizarcan.odea.util.Logger

class LibrarySyncWorker(
	context: Context,
	params: WorkerParameters,
	private val sessions: AccountSessions,
	private val notificationManager: NotificationManager
) : CoroutineWorker(context, params) {
	override suspend fun doWork(): Result {
		if (!inputData.isForCurrentAccount(sessions)) return Result.success()

		val syncCoordinator = sessions.current.value.scope.get<SyncCoordinator>()
		if (!syncCoordinator.isLoggedIn) return Result.success()

		val force = inputData.getBoolean(WorkKeys.FORCE, false)
		val isPeriodic = inputData.getBoolean(WorkKeys.PERIODIC, false)
		val showForeground = syncCoordinator.isFullSyncDue(force)
		var foregroundStarted = false
		var foregroundDenied = false

		suspend fun updateForeground(progress: Float, message: Int) {
			if (!showForeground || foregroundDenied) return
			if (!foregroundStarted && !isAppVisible()) return
			try {
				setForeground(createForegroundInfo(progress, message))
				foregroundStarted = true
			} catch (e: IllegalStateException) {
				foregroundDenied = true
				Logger.w("LibrarySyncWorker", "foreground service denied", e)
			}
		}

		updateForeground(0f, R.string.info_syncing)

		var lastProgressUpdateMs = 0L
		var lastMessage = -1

		return try {
			val onProgress: suspend (Float, Int) -> Unit = { progress, message ->
				val now = SystemClock.elapsedRealtime()
				val isBoundary = progress <= 0f || progress >= 1f || message != lastMessage
				if (isBoundary || now - lastProgressUpdateMs >= PROGRESS_UPDATE_INTERVAL_MS) {
					lastProgressUpdateMs = now
					lastMessage = message
					setProgress(
						workDataOf(
							WorkKeys.PROGRESS to progress,
							WorkKeys.MESSAGE to message
						)
					)

					updateForeground(progress, message)
				}
			}
			val result = if (force) {
				syncCoordinator.runManually(onProgress)
			} else {
				syncCoordinator.run(onProgress = onProgress)
			}

			if (result.isSuccess) {
				Result.success()
			} else {
				Logger.e("LibrarySyncWorker", "library sync failed", result.exceptionOrNull())
				retryOrFinish(isPeriodic)
			}
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			Logger.e("LibrarySyncWorker", "library sync failed", e)
			retryOrFinish(isPeriodic)
		}
	}

	private fun isAppVisible() =
		ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

	private fun retryOrFinish(isPeriodic: Boolean): Result {
		return when {
			runAttemptCount < 3 -> Result.retry()
			isPeriodic -> Result.success()
			else -> Result.failure()
		}
	}

	private fun createForegroundInfo(progress: Float, message: Int): ForegroundInfo {
		val title = applicationContext.getString(R.string.notice_syncing_library)
		val notification = notificationManager.createProgressNotification(
			id = NotificationIds.SYNC_LIBRARY,
			title = "$title (${(progress * 100).toInt()}%)",
			message = applicationContext.getString(message),
			progress = progress,
			indeterminate = progress <= 0f
		)

		return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			ForegroundInfo(
				NotificationIds.SYNC_LIBRARY,
				notification,
				ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
			)
		} else {
			ForegroundInfo(NotificationIds.SYNC_LIBRARY, notification)
		}
	}

	private companion object {
		const val PROGRESS_UPDATE_INTERVAL_MS = 250L
	}
}
