/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import io.github.nizarcan.odea.preferences.AccountPreferences
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.SessionState
import io.github.nizarcan.odea.domain.repository.DbRepository
import io.github.nizarcan.odea.util.Logger
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class SyncCoordinator(
	private val repository: DbRepository,
	private val actionProcessor: SyncActionProcessor,
	private val accountPreferences: AccountPreferences,
	private val sessionManager: SessionManager
) : AutoCloseable {
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
	private val fullSync = SharedSync(scope, ::runFullSync)
	private val mutex = Mutex()
	private val fullSyncThreshold = 1.hours
	private val refreshThreshold = 30.seconds
	private val isManualSyncPending = AtomicBoolean(false)

	val isLoggedIn: Boolean
		get() = sessionManager.sessionState.value is SessionState.Authenticated

	fun isFullSyncDue(force: Boolean = false): Boolean {
		return force || accountPreferences.lastFullSyncTime <= 0L ||
			Clock.System.now() - Instant.fromEpochMilliseconds(
			accountPreferences.lastFullSyncTime
		) > fullSyncThreshold
	}

	/** Joins the full sync that is already running, if any, instead of queueing another one. */
	suspend fun run(
		force: Boolean = false,
		onProgress: suspend (Float, Int) -> Unit = { _, _ -> }
	): Result<Unit> = if (isFullSyncDue(force)) {
		fullSync.joinOrStart(onProgress)
	} else {
		fullSync.joinRunning() ?: processActions()
	}

	/** Pulls the library again unless that just happened, local changes are sent either way. */
	suspend fun refresh(): Result<Unit> = run(force = !hasJustSynced())

	private fun hasJustSynced(): Boolean {
		val lastSync = Instant.fromEpochMilliseconds(accountPreferences.lastFullSyncTime)
		return Clock.System.now() - lastSync in Duration.ZERO..refreshThreshold
	}

	/**
	 * A full sync that also fetches playlists that did not change. A running sync picks this up
	 * when it gets to the playlists, if it is already past them another one is needed.
	 */
	suspend fun runManually(
		onProgress: suspend (Float, Int) -> Unit = { _, _ -> }
	): Result<Unit> {
		isManualSyncPending.set(true)
		val result = fullSync.joinOrStart(onProgress)
		return if (result.isSuccess && isLoggedIn && isManualSyncPending.get()) {
			fullSync.joinOrStart(onProgress)
		} else {
			result
		}
	}

	/**
	 * Waits for the running full sync, which also covers artists, playlists and genres. Returns
	 * `null` when none is running.
	 */
	suspend fun joinRunningFullSync(): Result<Unit>? = fullSync.joinRunning()

	private suspend fun runFullSync(
		onProgress: suspend (Float, Int) -> Unit
	): Result<Unit> = mutex.withLock {
		if (!isLoggedIn) return@withLock Result.success(Unit)

		actionProcessor.processPending()

		Logger.i("SyncCoordinator", "Starting full library pull...")

		val result = repository.syncEverything(
			refetchPlaylists = { isManualSyncPending.getAndSet(false) },
			onProgress = onProgress
		)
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

	/** Runs [block] while no sync can touch the library. A sync that starts meanwhile waits. */
	suspend fun <T> whileIdle(block: suspend () -> T): T = mutex.withLock { block() }

	override fun close() {
		scope.cancel()
	}
}
