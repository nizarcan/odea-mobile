/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer.impl.listeners

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import io.github.nizarcan.odea.domain.model.DomainPlaybackState
import io.github.nizarcan.odea.domain.server.ServerException
import io.github.nizarcan.odea.util.Logger
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal data class PlaybackReport(
	val songId: String,
	val positionMs: Long,
	val state: DomainPlaybackState,
	val playbackRate: Float
)

internal interface PlaybackReportTarget {
	/** Whether the server follows playback itself. The others only get told what is playing. */
	val acceptsReports: Boolean

	suspend fun report(report: PlaybackReport)

	suspend fun nowPlaying(songId: String)
}

/**
 * Keeps the server's idea of the playback session right with as few requests as possible.
 *
 * The server extrapolates the position of a playing session on its own, so it only has to hear about
 * changes it cannot predict. Callbacks only announce that something changed: what is sent is read
 * from [currentPlayback] once things settled and compared with what the server already assumes. One
 * coroutine sends everything, so reports cannot overtake each other.
 *
 * [scope] has to be confined to the thread [currentPlayback] and all functions are called on.
 */
internal class PlaybackReporter(
	private val scope: CoroutineScope,
	private val target: PlaybackReportTarget,
	private val isReachable: StateFlow<Boolean>,
	private val currentPlayback: () -> PlaybackReport?,
	private val now: () -> Long
) {
	private class Session(val report: PlaybackReport, val reportedAt: Long)

	private val changes = Channel<Unit>(Channel.CONFLATED)
	private var session: Session? = null
	private var hasSeeked = false
	private var needsNowPlaying = true
	private var failures = 0

	private val worker = scope.launch {
		for (change in changes) {
			do {
				val hasSettled = withTimeoutOrNull(SETTLE_TIME) { changes.receive() } == null
			} while (!hasSettled)
			deliver()
		}
	}

	private val reachabilityJob = scope.launch {
		isReachable.filter { it }.collect { changed() }
	}

	fun changed() {
		failures = 0
		changes.trySend(Unit)
	}

	fun started() {
		needsNowPlaying = true
		changed()
	}

	fun seeked() {
		hasSeeked = true
		changed()
	}

	/** Ends the session on the server. Nothing is reported afterwards. */
	fun stop() {
		val stopped = session?.let { stopReport(it, currentPlayback()) }
		reachabilityJob.cancel()
		scope.launch {
			worker.cancelAndJoin()
			if (stopped == null || !target.acceptsReports || !isReachable.value) return@launch
			withTimeoutOrNull(STOP_TIMEOUT) { send { target.report(stopped) } }
		}
	}

	private suspend fun deliver() {
		if (!isReachable.value) return

		val playback = currentPlayback()
		val readAt = now()

		val isDelivered = if (target.acceptsReports) {
			val report = nextReport(playback)
			hasSeeked = false
			report == null || send { target.report(report) }.also { isSent ->
				if (isSent) {
					session = Session(report, readAt)
						.takeIf { report.state != DomainPlaybackState.STOPPED }
				} else {
					hasSeeked = true
				}
			}
		} else if (needsNowPlaying && playback?.state == DomainPlaybackState.PLAYING) {
			send { target.nowPlaying(playback.songId) }.also { if (it) needsNowPlaying = false }
		} else {
			true
		}

		if (!isDelivered && ++failures < MAX_ATTEMPTS) {
			scope.launch {
				delay(RETRY_DELAY)
				changes.trySend(Unit)
			}
		}
	}

	private fun nextReport(playback: PlaybackReport?): PlaybackReport? {
		val session = session
			?: return playback?.takeIf { it.state == DomainPlaybackState.PLAYING }
		if (playback == null || playback.state == DomainPlaybackState.STOPPED) {
			return stopReport(session, playback)
		}

		val reported = session.report
		val tolerance = if (hasSeeked) SEEK_TOLERANCE_MS else DRIFT_TOLERANCE_MS
		val isKnown = playback.songId == reported.songId &&
			playback.state == reported.state &&
			playback.playbackRate == reported.playbackRate &&
			abs(playback.positionMs - assumedPositionMs(session)) <= tolerance
		return playback.takeUnless { isKnown }
	}

	private fun stopReport(session: Session, playback: PlaybackReport?) = session.report.copy(
		positionMs = playback?.takeIf { it.songId == session.report.songId }?.positionMs
			?: assumedPositionMs(session),
		state = DomainPlaybackState.STOPPED
	)

	private fun assumedPositionMs(session: Session): Long {
		val report = session.report
		if (report.state != DomainPlaybackState.PLAYING) return report.positionMs
		return report.positionMs +
			((now() - session.reportedAt) * report.playbackRate.toDouble()).roundToLong()
	}

	/** Returns whether there is no point in sending the same request again. */
	private suspend fun send(request: suspend () -> Unit): Boolean = try {
		request()
		true
	} catch (e: CancellationException) {
		throw e
	} catch (e: ServerException) {
		Logger.w(TAG, "the server rejected a playback report", e)
		true
	} catch (e: Exception) {
		// the message can contain the request URL and with it the credentials
		Logger.w(TAG, "could not send a playback report: ${e::class.simpleName}")
		false
	}

	private companion object {
		const val TAG = "PlaybackReporter"
		const val DRIFT_TOLERANCE_MS = 5_000L
		const val SEEK_TOLERANCE_MS = 1_000L
		const val MAX_ATTEMPTS = 3
		val SETTLE_TIME = 400.milliseconds
		val RETRY_DELAY = 10.seconds
		val STOP_TIMEOUT = 5.seconds
	}
}
