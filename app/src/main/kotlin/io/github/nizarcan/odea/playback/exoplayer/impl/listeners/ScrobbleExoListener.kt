package io.github.nizarcan.odea.playback.exoplayer.impl.listeners

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.supportsExtension
import io.github.nizarcan.odea.domain.model.DomainPlaybackState
import io.github.nizarcan.odea.domain.server.ServerExtension
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class ScrobbleExoListener(
	private val player: Player,
	private val isReachable: StateFlow<Boolean>,
	private val sessionManager: SessionManager,
	private val preferenceManager: PreferenceManager,
	private val queueScrobble: (songId: String, time: Instant) -> Unit,
	playerDispatcher: CoroutineDispatcher = Dispatchers.Main,
	private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
	private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime
) : Player.Listener {
	private var currentMediaId: String? = null
	private var hasScrobbledCurrent = false
	private var progressJob: Job? = null
	private var accumulatedPlayTime: Long = 0
	private val scope = CoroutineScope(SupervisorJob() + playerDispatcher)

	private val reportTarget = object : PlaybackReportTarget {
		override val acceptsReports: Boolean
			get() = sessionManager.supportsExtension(ServerExtension.OPENSUBSONIC_PLAYBACK_REPORT)

		override suspend fun report(report: PlaybackReport) = withContext(ioDispatcher) {
			sessionManager.api.reportPlayback(
				id = report.songId,
				positionMs = report.positionMs,
				state = report.state,
				playbackRate = report.playbackRate
			)
		}

		override suspend fun nowPlaying(songId: String) {
			if (!preferenceManager.enableScrobbling) return
			withContext(ioDispatcher) {
				sessionManager.api.scrobble(songId, submission = false)
			}
		}
	}

	private val reporter = PlaybackReporter(
		scope = scope,
		target = reportTarget,
		isReachable = isReachable,
		currentPlayback = ::currentPlayback,
		now = elapsedRealtime
	)

	init {
		player.addListener(this)
	}

	private fun currentPlayback(): PlaybackReport? {
		val songId = player.currentMediaItem?.mediaId
			?.takeUnless { it.startsWith(RADIO_PREFIX) }
			?: return null
		return PlaybackReport(
			songId = songId,
			positionMs = player.currentPosition.coerceAtLeast(0L),
			state = when {
				player.playbackState == Player.STATE_ENDED ||
					player.playbackState == Player.STATE_IDLE -> DomainPlaybackState.STOPPED
				player.playWhenReady &&
					player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE ->
					DomainPlaybackState.PLAYING
				else -> DomainPlaybackState.PAUSED
			},
			playbackRate = player.playbackParameters.speed
		)
	}

	private fun scrobbleSubmission(songId: String?) {
		if (!preferenceManager.enableScrobbling || songId == null) return

		scope.launch(ioDispatcher) {
			val currentTime = Clock.System.now()

			if (isReachable.value) {
				runCatching {
					sessionManager.api.scrobble(songId, submission = true, time = currentTime)
					return@launch
				}
			}
			queueScrobble(songId, currentTime)
		}
	}

	override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
		currentMediaId = mediaItem?.mediaId
		hasScrobbledCurrent = false
		accumulatedPlayTime = 0
		progressJob?.cancel()
		reporter.started()

		if (mediaItem != null && player.isPlaying) startProgressTracker()
	}

	private fun needsProgressTracking() = sessionManager.progress == null &&
		preferenceManager.enableScrobbling && !hasScrobbledCurrent

	private fun startProgressTracker() {
		progressJob?.cancel()
		if (!needsProgressTracking()) return

		progressJob = scope.launch {
			var lastTickTime = elapsedRealtime()

			while (isActive && needsProgressTracking()) {
				val now = elapsedRealtime()
				accumulatedPlayTime += now - lastTickTime
				lastTickTime = now

				checkProgress()

				delay(2.seconds)
			}
		}
	}

	private fun checkProgress() {
		if (hasScrobbledCurrent) return

		val duration = player.duration
		if (duration <= 0) return

		val percent = accumulatedPlayTime.toFloat() / duration.toFloat()
		val playedEnoughPercent = percent >= preferenceManager.scrobblePercentage
		val isValidSong = duration >= preferenceManager.minDurationToScrobble * 1000

		if (isValidSong && playedEnoughPercent) {
			scrobbleSubmission(currentMediaId)
			hasScrobbledCurrent = true
		}
	}

	override fun onPositionDiscontinuity(
		oldPosition: Player.PositionInfo,
		newPosition: Player.PositionInfo,
		reason: Int
	) {
		val isSeekOrRepeat = reason == Player.DISCONTINUITY_REASON_SEEK ||
			reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
		if (!isSeekOrRepeat) return

		val jumpedToStart = newPosition.positionMs < 5000L
		val wasFurtherAlong = oldPosition.positionMs > 10000L

		if (jumpedToStart && wasFurtherAlong) {
			hasScrobbledCurrent = false
			accumulatedPlayTime = 0
			if (player.isPlaying) startProgressTracker()
		}

		reporter.seeked()
	}

	override fun onIsPlayingChanged(isPlaying: Boolean) {
		if (isPlaying) startProgressTracker() else progressJob?.cancel()
		reporter.changed()
	}

	override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = reporter.changed()

	override fun onPlaybackStateChanged(playbackState: Int) = reporter.changed()

	override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) =
		reporter.changed()

	fun release() {
		progressJob?.cancel()
		player.removeListener(this)
		reporter.stop()
	}

	private companion object {
		const val RADIO_PREFIX = "radio_"
	}
}
