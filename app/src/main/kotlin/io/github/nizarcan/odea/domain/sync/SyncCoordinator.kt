/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import io.github.nizarcan.odea.preferences.AccountPreferences
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.SessionState
import io.github.nizarcan.odea.domain.repository.DbRepository
import io.github.nizarcan.odea.util.Logger
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class SyncCoordinator(
	private val repository: DbRepository,
	private val actionProcessor: SyncActionProcessor,
	private val accountPreferences: AccountPreferences,
	private val sessionManager: SessionManager
) {
	private val mutex = Mutex()
	private val fullSyncThreshold = 1.hours

	val isLoggedIn: Boolean
		get() = sessionManager.sessionState.value is SessionState.Authenticated

	fun isFullSyncDue(force: Boolean = false): Boolean {
		return force || accountPreferences.lastFullSyncTime <= 0L ||
			Clock.System.now() - Instant.fromEpochMilliseconds(
			accountPreferences.lastFullSyncTime
		) > fullSyncThreshold
	}

	suspend fun run(
		force: Boolean = false,
		onProgress: suspend (Float, Int) -> Unit = { _, _ -> }
	): Result<Unit> = mutex.withLock {
		if (!isLoggedIn) return@withLock Result.success(Unit)

		val actionResult = actionProcessor.processPending()

		if (!isFullSyncDue(force)) {
			return@withLock actionResult
		}

		Logger.i("SyncCoordinator", "Starting full library pull...")

		val result = repository.syncEverything(onProgress)
		result.onSuccess {
			accountPreferences.lastFullSyncTime = Clock.System.now().toEpochMilliseconds()
			Logger.i("SyncCoordinator", "Full library sync complete.")
		}.onFailure {
			if (it is CancellationException) throw it
			Logger.e("SyncCoordinator", "couldn't sync library", it)
		}

		result
	}

	suspend fun processActions(): Result<Unit> = mutex.withLock {
		if (!isLoggedIn) return@withLock Result.success(Unit)
		actionProcessor.processPending()
	}

	suspend fun awaitIdle() {
		mutex.withLock { }
	}
}
