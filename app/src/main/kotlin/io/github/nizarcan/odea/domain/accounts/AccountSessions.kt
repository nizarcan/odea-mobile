/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.domain.manager.session.DownloadManager
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.SyncManager
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.playback.exoplayer.ExoStateHolder
import io.github.nizarcan.odea.util.Logger
import org.koin.core.Koin
import java.util.concurrent.atomic.AtomicLong

/**
 * Owns the Koin scope of the active account and serializes switches.
 *
 * A switch quiesces the old account, writes the new active id, opens the new scope and emits it.
 * The old scope is closed by the UI when its tree leaves composition (with a fallback timer in
 * case no UI is attached).
 */
class AccountSessions(
	private val koin: Koin,
	private val accountStore: AccountStore,
	private val releaseGraceMillis: Long = RELEASE_GRACE_MS,
	private val dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
	private val internalScope: CoroutineScope = CoroutineScope(SupervisorJob() + dispatcher)
) {
	private companion object {
		const val TAG = "AccountSessions"
		const val RELEASE_GRACE_MS = 5_000L
		const val QUIESCE_TIMEOUT_MS = 1_500L
	}

	private val mutex = Mutex()
	private val counter = AtomicLong()
	private val openSessions = java.util.Collections.synchronizedSet(mutableSetOf<AccountSession>())

	private val _current = MutableStateFlow(open(accountStore.activeAccountId))
	val current: StateFlow<AccountSession> = _current.asStateFlow()

	private val _switching = MutableStateFlow<String?>(null)

	/** Target account id while a switch is running, for the account sheet's progress row. */
	val switching: StateFlow<String?> = _switching.asStateFlow()

	/** Account ids whose scope is still open, including the old tree while it fades out. */
	fun openAccountIds(): Set<String> = synchronized(openSessions) {
		openSessions.mapNotNull { it.accountId }.toSet()
	}

	/**
	 * Opens a session without touching the active account or the persisted id. Used by graph
	 * instrumentation tests.
	 */
	internal fun openSessionForTesting(accountId: String?): AccountSession = open(accountId)

	fun requestSwitch(accountId: String?) {
		internalScope.launch { switchTo(accountId) }
	}

	suspend fun switchTo(accountId: String?) {
		mutex.withLock {
			val old = _current.value
			if (old.accountId == accountId) return

			_switching.value = accountId
			try {
				quiesce(old)

				// only this class writes the active id from now on
				accountStore.setActiveAccountId(accountId)

				val next = open(accountId)
				prewarm(next)

				_current.value = next
				scheduleRelease(old)
			} catch (e: Exception) {
				// do not leave the store pointing at an account the app never opened
				accountStore.setActiveAccountId(old.accountId)
				Logger.e(TAG, "Could not switch to account $accountId", e)
			} finally {
				_switching.value = null
			}
		}
	}

	/** Closes a session after its UI tree is gone. Idempotent, and never closes the live one. */
	@Synchronized
	fun release(session: AccountSession) {
		if (session === _current.value) return
		if (session.released) return

		runCatching { session.viewModelStore.clear() }
			.onFailure { Logger.e(TAG, "Could not clear view models", it) }
		runCatching { session.scope.close() }
			.onFailure { Logger.e(TAG, "Could not close account scope", it) }

		// signal only after the database and every scoped client are really closed
		openSessions.remove(session)
		session.markReleased()
	}

	suspend fun awaitReleased(session: AccountSession) {
		session.awaitRelease()
	}

	/** Waits until no non-live session for [accountId] is still open (e.g. before deleting its DB). */
	suspend fun awaitReleased(accountId: String) {
		while (true) {
			val live = synchronized(openSessions) {
				openSessions.filter { it !== _current.value && it.accountId == accountId }
			}
			if (live.isEmpty()) return
			live.forEach { it.awaitRelease() }
		}
	}

	private fun open(accountId: String?): AccountSession {
		val id = "account-session-${counter.incrementAndGet()}"
		val scope = koin.createScope<AccountSession>(id)
		val session = AccountSession(accountId, scope)
		scope.declare(session)
		openSessions.add(session)
		return session
	}

	private suspend fun quiesce(session: AccountSession) = withContext(dispatcher) {
		runCatching { session.createdOrNull(PlayerRepository::class)?.prepareForAccountSwitch() }
			.onFailure { Logger.e(TAG, "Could not save playback before switching", it) }
		runCatching { session.createdOrNull(ExoStateHolder::class)?.flushAudiobookProgress() }
			.onFailure { Logger.e(TAG, "Could not flush audiobook progress", it) }

		runCatching {
			withTimeoutOrNull(QUIESCE_TIMEOUT_MS) {
				session.createdOrNull(SyncManager::class)?.stopPeriodicSyncAndWait()
			}
		}.onFailure { Logger.e(TAG, "Could not stop sync before switching", it) }

		runCatching {
			withTimeoutOrNull(QUIESCE_TIMEOUT_MS) {
				session.createdOrNull(DownloadManager::class)?.cancelAllActiveDownloadsAndWait()
			}
		}.onFailure { Logger.e(TAG, "Could not cancel downloads before switching", it) }

		// release the old player stack here; the service keeps its media session (and Android Auto's
		// connection to it) and attaches the next account's player once the switch is emitted
		runCatching { session.createdOrNull(PlayerRepository::class)?.close() }
			.onFailure { Logger.e(TAG, "Could not release the player", it) }
		runCatching {
			withTimeoutOrNull(QUIESCE_TIMEOUT_MS) {
				session.createdOrNull(ExoStateHolder::class)?.flushPlaybackState()
			}
		}.onFailure { Logger.e(TAG, "Could not flush playback state before switching", it) }
		runCatching { session.createdOrNull(ExoStateHolder::class)?.releasePlayer() }
			.onFailure { Logger.e(TAG, "Could not release the session player", it) }
	}

	private suspend fun prewarm(session: AccountSession) = withContext(Dispatchers.IO) {
		runCatching { session.scope.getOrNull<AlbumDao>()?.getAlbumCount() }
			.onFailure { Logger.w(TAG, "Could not warm the account database", it) }

		// resolving the session manager starts its credential restore early
		runCatching { session.scope.getOrNull<SessionManager>() }
			.onFailure { Logger.w(TAG, "Could not warm the session", it) }
	}

	private fun scheduleRelease(session: AccountSession) {
		internalScope.launch {
			delay(releaseGraceMillis)
			release(session)
		}
	}
}
