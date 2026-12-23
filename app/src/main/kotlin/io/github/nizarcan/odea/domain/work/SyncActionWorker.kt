/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import io.github.nizarcan.odea.domain.accounts.AccountSessions
import io.github.nizarcan.odea.domain.sync.SyncCoordinator
import io.github.nizarcan.odea.util.Logger

class SyncActionWorker(
	context: Context,
	params: WorkerParameters,
	private val sessions: AccountSessions
) : CoroutineWorker(context, params) {
	override suspend fun doWork(): Result {
		if (!inputData.isForCurrentAccount(sessions)) return Result.success()

		val syncCoordinator = sessions.current.value.scope.get<SyncCoordinator>()

		return try {
			val result = syncCoordinator.processActions()

			if (result.isSuccess) {
				Result.success()
			} else {
				Logger.e("SyncActionWorker", "sync actions failed", result.exceptionOrNull())
				if (runAttemptCount < 5) Result.retry() else Result.failure()
			}
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			Logger.e("SyncActionWorker", "sync actions failed", e)
			if (runAttemptCount < 5) Result.retry() else Result.failure()
		}
	}
}
