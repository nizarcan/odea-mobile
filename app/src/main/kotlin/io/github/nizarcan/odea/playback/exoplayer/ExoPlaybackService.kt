/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer

import android.app.PendingIntent
import android.content.Intent
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.accounts.AccountSessions
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.domain.manager.runtime.NotificationIds
import io.github.nizarcan.odea.domain.manager.runtime.NotificationStringIds
import io.github.nizarcan.odea.playback.exoplayer.impl.library.CarMediaLibraryCallback
import io.github.nizarcan.odea.util.Logger

/**
 * Owns a single media session for the whole process. Accounts come and go (each one owns its
 * [ExoStateHolder] and player), but the session stays: Android Auto binds to it once and must keep
 * working after the account is switched, from the phone or from the car.
 */
@OptIn(UnstableApi::class)
class ExoPlaybackService : MediaLibraryService(), KoinComponent {
	private companion object {
		const val TAG = "ExoPlaybackService"
	}

	private val accountSessions: AccountSessions by inject()
	private val accountStore: AccountStore by inject()

	private val serviceScope = MainScope()

	private lateinit var libraryCallback: CarMediaLibraryCallback
	private var librarySession: MediaLibrarySession? = null
	private var observeJob: Job? = null

	/** The account holder whose player is (or will be) attached to [librarySession]. */
	private var attachedHolder: ExoStateHolder? = null

	/** Stands in while no account player is attached, e.g. halfway through a switch. */
	private val idlePlayer by lazy { IdlePlayer(mainLooper) }

	override fun onCreate() {
		super.onCreate()

		val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
			.apply {
				setChannelId(NotificationStringIds.CHANNEL_MEDIA_SESSION_ID)
				setNotificationId(NotificationIds.MEDIA_SESSION)
				setChannelName(R.string.media_session_channel_name)
			}.build()
			.apply {
				setSmallIcon(R.drawable.ic_odea)
			}

		setMediaNotificationProvider(notificationProvider)

		libraryCallback = CarMediaLibraryCallback(
			context = this,
			scope = serviceScope,
			accountSessions = accountSessions,
			accountStore = accountStore,
			holder = { attachedHolder },
			attachPlayer = { librarySession?.let(::attachCurrent) }
		)

		// follow account switches while the session is alive
		serviceScope.launch {
			accountSessions.current.drop(1).collect {
				librarySession?.let { session -> attachCurrent(session) }
			}
		}
	}

	override fun onGetSession(
		controllerInfo: MediaSession.ControllerInfo
	): MediaLibrarySession {
		librarySession?.let { session ->
			attachCurrent(session)
			return session
		}
		return buildSession()
	}

	private fun buildSession(): MediaLibrarySession {
		val holder = currentHolder()
		val session = MediaLibrarySession.Builder(
			this,
			holder?.takeIf { it.isPlayerReady }?.sessionPlayer ?: idlePlayer,
			libraryCallback
		)
			.setPeriodicPositionUpdateEnabled(false) // fix android auto queue randomly jumping to the top
			.apply { sessionActivity()?.let(::setSessionActivity) }
			.build()

		librarySession = session
		holder?.let { bind(session, it) }
		observeJob = libraryCallback.observe(session)
		return session
	}

	/** Attaches the active account's player, building it if needed. */
	private fun attachCurrent(session: MediaLibrarySession) {
		val holder = currentHolder() ?: run {
			session.player = idlePlayer
			return
		}
		bind(session, holder)
	}

	private fun currentHolder(): ExoStateHolder? {
		val account = accountSessions.current.value
		val holder = runCatching { account.scope.get<ExoStateHolder>() }
			.onFailure { Logger.e(TAG, "Could not resolve the player of ${account.accountId}", it) }
			.getOrNull()
			?: return null

		if (holder !== attachedHolder) {
			attachedHolder?.let(::detach)
			attachedHolder = holder

			holder.onPlayerCreated = { created ->
				librarySession?.takeIf { attachedHolder === created }?.let { bind(it, created) }
			}
			holder.onPlayerReleasing = { releasing ->
				librarySession?.takeIf { attachedHolder === releasing }?.let { session ->
					// never leave the session on a released player
					session.player = idlePlayer
				}
			}
		}

		runCatching { holder.ensureInitialized() }
			.onFailure { Logger.e(TAG, "Could not create the player for ${account.accountId}", it) }
		return holder
	}

	private fun bind(session: MediaLibrarySession, holder: ExoStateHolder) {
		if (!holder.isPlayerReady) return
		if (session.player !== holder.sessionPlayer) session.player = holder.sessionPlayer
		holder.attachedSession = session
		session.setCustomLayout(holder.customLayout())
	}

	private fun detach(holder: ExoStateHolder) {
		holder.onPlayerCreated = null
		holder.onPlayerReleasing = null
		holder.attachedSession = null
		librarySession?.let { session ->
			if (holder.isPlayerReady && session.player === holder.sessionPlayer) {
				session.player = idlePlayer
			}
		}
	}

	private fun sessionActivity(): PendingIntent? {
		val intent = packageManager.getLaunchIntentForPackage(packageName)
			?.apply {
				flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
			}
			?: return null

		return PendingIntent.getActivity(
			this,
			0,
			intent,
			PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
		)
	}

	override fun onTaskRemoved(rootIntent: Intent?) {
		runCatching { attachedHolder?.flushPlaybackStateBlocking() }
			.onFailure { Logger.w(TAG, "Could not flush playback state on task removal", it) }
		// keep playing for Android Auto (and the notification) when the phone UI is swiped away
		if (!isPlaybackOngoing) pauseAllPlayersAndStopSelf()
	}

	override fun onDestroy() {
		observeJob?.cancel()
		serviceScope.cancel()
		stopForeground(STOP_FOREGROUND_REMOVE)

		// never create a holder here; only tear down the one that was attached
		attachedHolder?.let { holder ->
			runCatching { holder.flushPlaybackStateBlocking() }
				.onFailure { Logger.w(TAG, "Could not flush playback state before destroy", it) }
			detach(holder)
			runCatching { holder.releasePlayer() }
				.onFailure { Logger.e(TAG, "Could not release the player", it) }
		}
		attachedHolder = null

		librarySession?.release()
		librarySession = null
		idlePlayer.release()

		super.onDestroy()
		stopSelf()
	}

	/** An empty player that accepts no commands. */
	private class IdlePlayer(looper: Looper) : SimpleBasePlayer(looper) {
		override fun getState(): State = State.Builder()
			.setAvailableCommands(Player.Commands.EMPTY)
			.build()

		override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()
	}
}
