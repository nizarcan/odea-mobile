package io.github.nizarcan.odea.playback.exoplayer.impl.listeners

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.util.Log
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.getSystemService
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import night.milkyway.antisocialcord.DiscordRpcClient
import night.milkyway.antisocialcord.model.Activity
import night.milkyway.antisocialcord.model.ActivityAssets
import night.milkyway.antisocialcord.model.ActivityTimestamps
import night.milkyway.antisocialcord.model.ActivityType
import night.milkyway.antisocialcord.model.StatusDisplayType
import io.github.nizarcan.odea.discord.CoverArtUploadManager
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.settings.DiscordStatusType
import io.github.nizarcan.odea.domain.repository.AlbumRepository
import io.github.nizarcan.odea.domain.repository.SongRepository

class ExoDiscordIntegrationImpl(
	val player: Player,
	private val context: Context,
	private val preferenceManager: PreferenceManager,
	private val songRepository: SongRepository,
	private val albumRepository: AlbumRepository,
	private val coverArtUploadManager: CoverArtUploadManager
) : ExoDiscordIntegration {

	private val powerManager =
		context.getSystemService<PowerManager>()!! // idk why this would ever be null but yk

	private val client = DiscordRpcClient(context)
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
	private val mutex = Mutex()
	private val powerSaveChangedFlow = callbackFlow {
		val receiver = object : BroadcastReceiver() {
			override fun onReceive(p0: Context?, p1: Intent?) {
				trySend(powerManager.isPowerSaveMode)
			}
		}

		context.registerReceiver(
			receiver,
			IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
		)

		awaitClose { context.unregisterReceiver(receiver) }
	}.distinctUntilChanged()

	companion object {
		const val INVISIBLE_CHARACTER = '\u00A0'
		const val TAG = "ExoDiscordIntegration"
	}

	init {
		@OptIn(ExperimentalCoroutinesApi::class)
		launch {
			snapshotFlow { preferenceManager.enableDiscordIntegration }
				.distinctUntilChanged()
				.flatMapLatest { enabled ->
					if (!enabled) {
						setCurrentActivity(null)
						emptyFlow()
					} else {
						merge(
							snapshotFlow { preferenceManager.disableRpcWhenPowerSaving },
							snapshotFlow { preferenceManager.discordStatusType },
							snapshotFlow { preferenceManager.discordAppId },
							powerSaveChangedFlow
						)
					}
				}
				.collect {
					setCurrentActivity(player.currentMediaItem)
				}
		}
	}

	private fun launch(block: suspend CoroutineScope.() -> Unit) {
		scope.launch(block = block)
	}

	override fun onMediaItemTransition(
		mediaItem: MediaItem?,
		reason: @Player.MediaItemTransitionReason Int
	) {
		if (!preferenceManager.enableDiscordIntegration && !client.isConnectionReady) return
		launch {
			setCurrentActivity(mediaItem)
		}
	}

	override fun onPlaybackStateChanged(playbackState: @Player.State Int) {
		if (playbackState != Player.STATE_READY) return
		if (!preferenceManager.enableDiscordIntegration && !client.isConnectionReady) return
		launch {
			setCurrentActivity(player.currentMediaItem)
		}
	}

	override fun onPositionDiscontinuity(
		oldPosition: Player.PositionInfo,
		newPosition: Player.PositionInfo,
		reason: @Player.DiscontinuityReason Int
	) {
		if (!preferenceManager.enableDiscordIntegration && !client.isConnectionReady) return
		val isSeekOrRepeat = reason == Player.DISCONTINUITY_REASON_SEEK ||
			reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
		val jumpedToStart = newPosition.positionMs < 5000L
		val wasFurtherAlong = oldPosition.positionMs > 10000L
		if (!isSeekOrRepeat || !jumpedToStart || !wasFurtherAlong) return

		val item = player.currentMediaItem ?: return
		launch {
			setCurrentActivity(item)
		}
	}

	override fun onIsPlayingChanged(isPlaying: Boolean) {
		if (!preferenceManager.enableDiscordIntegration && !client.isConnectionReady) return
		launch {
			if (!isPlaying) {
				setCurrentActivity(null)
			} else {
				setCurrentActivity(player.currentMediaItem)
			}
		}
	}

	override fun release() {
		scope.cancel()
		runCatching { client.disconnect() }
	}

	private fun isIntegrationEnabled() = preferenceManager.enableDiscordIntegration
		&& (!preferenceManager.disableRpcWhenPowerSaving
		|| !powerManager.isPowerSaveMode)

	private suspend fun setCurrentActivity(mediaItem: MediaItem?) = mutex.withLock {
		try {
			val enabled = isIntegrationEnabled()
			if (!enabled && !client.isConnectionReady) return@withLock

			if (enabled) {
				if (!client.isConnectionReady && mediaItem != null) {
					client.connect(preferenceManager.discordAppId)
				}

				if ((!player.isPlaying || mediaItem == null) && client.isConnectionReady) {
					client.clearActivity()
					return@withLock
				}

				val song = mediaItem?.let { songRepository.getSongById(it.mediaId) }
				val album = song?.albumId?.let { albumRepository.getAlbumById(it) }

				if (song != null) {
					val activity = createDiscordActivity(song = song, album = album)
					client.setActivity(activity)
					return@withLock
				}
			}
			if (client.isConnectionReady) {
				client.clearActivity()
			}

			if (client.isConnectionReady && !enabled) {
				client.setActivity(null) {
					client.disconnect()
				}
			}
		} catch (ex: Exception) {
			Log.e(TAG, "could not set current activity", ex)
		}
	}

	private suspend fun createDiscordActivity(song: DomainSong, album: DomainAlbum?): Activity {
		val nowMs = System.currentTimeMillis()
		val currentPosMs = player.currentPosition.coerceAtLeast(0L)
		val startSec = (nowMs - currentPosMs)
		val endSec = if (player.duration > 0) {
			(startSec + player.duration)
		} else {
			null
		}

		val largeImage = (song.coverArtId ?: album?.coverArtId)
			?.let { coverArtUploadManager.getPublicUrl(it) }

		return Activity(
			name = "Odea",
			activityType = ActivityType.LISTENING,
			state = song.artistName?.padEnd(2, INVISIBLE_CHARACTER),
			details = song.title.padEnd(2, INVISIBLE_CHARACTER),
			statusDisplayType = preferenceManager.discordStatusType.wrappedType(),
			assets = ActivityAssets(
				largeUrl = null,
				largeImage = largeImage,
				largeText = song.albumTitle?.padEnd(2, INVISIBLE_CHARACTER),
				smallImage = null,
				smallText = null,
				smallUrl = null
			),
			timestamps = endSec?.let { ActivityTimestamps(startSec, endSec) }
		)
	}

	fun DiscordStatusType.wrappedType() = when (this) {
		DiscordStatusType.ArtistName -> StatusDisplayType.STATE
		DiscordStatusType.SongName -> StatusDisplayType.DETAILS
		DiscordStatusType.AppName -> StatusDisplayType.NAME
	}
}
