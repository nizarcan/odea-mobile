/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer.impl.listeners

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import io.github.nizarcan.odea.domain.model.DomainPlaybackState
import io.github.nizarcan.odea.domain.model.DomainPlaybackState.PAUSED
import io.github.nizarcan.odea.domain.model.DomainPlaybackState.PLAYING
import io.github.nizarcan.odea.domain.model.DomainPlaybackState.STOPPED
import io.github.nizarcan.odea.domain.server.MusicServer
import io.github.nizarcan.odea.domain.server.ServerExtension
import io.github.nizarcan.odea.domain.server.ServerInfo
import io.github.nizarcan.odea.testing.SyncTestEnvironment
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy
import kotlin.math.roundToLong
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackReportsTest {
	private data class Report(val songId: String, val positionMs: Long, val state: DomainPlaybackState)

	private class RecordingServer(
		private val delegate: MusicServer,
		private val extensions: Set<ServerExtension>
	) : MusicServer by delegate {
		val reports = mutableListOf<Report>()
		val nowPlaying = mutableListOf<String>()
		val scrobbles = mutableListOf<String>()
		var failNextReports = 0

		val requestCount: Int
			get() = reports.size + nowPlaying.size + scrobbles.size

		override suspend fun serverInfo() = ServerInfo(extensions = extensions, type = "navidrome")

		override suspend fun reportPlayback(
			id: String,
			positionMs: Long,
			state: DomainPlaybackState,
			playbackRate: Float
		) {
			if (failNextReports > 0) {
				failNextReports--
				throw IOException("connection reset")
			}
			reports += Report(id, positionMs, state)
		}

		override suspend fun scrobble(id: String, submission: Boolean, time: Instant?) {
			(if (submission) scrobbles else nowPlaying) += id
		}
	}

	/** Sends the same callbacks ExoPlayer does for each action. */
	private class FakePlayer(private val time: () -> Long) {
		private val listeners = mutableListOf<Player.Listener>()
		private var item: MediaItem? = null
		private var state = Player.STATE_IDLE
		private var playWhenReady = false
		private var speed = 1f
		private var anchorPosition = 0L
		private var anchorTime = 0L

		private val isPlaying get() = playWhenReady && state == Player.STATE_READY

		val position: Long
			get() = if (!isPlaying) anchorPosition else {
				(anchorPosition + (time() - anchorTime) * speed).roundToLong().coerceAtMost(DURATION_MS)
			}

		val player = Proxy.newProxyInstance(
			Player::class.java.classLoader,
			arrayOf(Player::class.java)
		) { _, method, args ->
			when (method.name) {
				"addListener" -> listeners.add(args[0] as Player.Listener).let { }
				"removeListener" -> listeners.remove(args[0]).let { }
				"getCurrentMediaItem" -> item
				"getCurrentPosition" -> position
				"getDuration" -> DURATION_MS
				"getPlaybackState" -> state
				"getPlayWhenReady" -> playWhenReady
				"isPlaying" -> isPlaying
				"getPlaybackSuppressionReason" -> Player.PLAYBACK_SUPPRESSION_REASON_NONE
				"getPlaybackParameters" -> PlaybackParameters(speed)
				else -> error("unexpected call to ${method.name}")
			}
		} as Player

		private fun anchor(position: Long) {
			anchorPosition = position
			anchorTime = time()
		}

		private fun change(block: () -> Unit) {
			val wasPlaying = isPlaying
			val oldState = state
			block()
			if (state != oldState) listeners.toList().forEach { it.onPlaybackStateChanged(state) }
			if (isPlaying != wasPlaying) listeners.toList().forEach { it.onIsPlayingChanged(isPlaying) }
		}

		private fun discontinuity(from: Long, to: Long, reason: Int) = listeners.toList().forEach {
			it.onPositionDiscontinuity(positionInfo(from), positionInfo(to), reason)
		}

		private fun positionInfo(position: Long) =
			Player.PositionInfo(null, 0, item, null, 0, position, position, -1, -1)

		fun load(songId: String, positionMs: Long = 0) {
			change {
				item = MediaItem.Builder().setMediaId(songId).build()
				anchor(positionMs)
				state = Player.STATE_BUFFERING
			}
			listeners.toList().forEach {
				it.onMediaItemTransition(item, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
			}
		}

		fun ready() = change {
			anchor(anchorPosition)
			state = Player.STATE_READY
		}

		fun rebuffer() {
			val at = position
			change {
				anchor(at)
				state = Player.STATE_BUFFERING
			}
		}

		fun setPlayWhenReady(value: Boolean) {
			val at = position
			change {
				anchor(at)
				playWhenReady = value
				listeners.toList().forEach {
					it.onPlayWhenReadyChanged(value, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
				}
			}
		}

		fun seekTo(positionMs: Long) {
			val from = position
			change {
				anchor(positionMs)
				state = Player.STATE_BUFFERING
			}
			discontinuity(from, positionMs, Player.DISCONTINUITY_REASON_SEEK)
			ready()
		}

		fun setSpeed(value: Float) {
			anchor(position)
			speed = value
			listeners.toList().forEach { it.onPlaybackParametersChanged(PlaybackParameters(value)) }
		}

		fun autoAdvance(songId: String) {
			val from = position
			item = MediaItem.Builder().setMediaId(songId).build()
			anchor(0)
			discontinuity(from, 0, Player.DISCONTINUITY_REASON_AUTO_TRANSITION)
			listeners.toList().forEach {
				it.onMediaItemTransition(item, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
			}
		}

		fun end() {
			val at = position
			change {
				anchor(at)
				state = Player.STATE_ENDED
			}
		}

		fun clear() {
			change {
				item = null
				anchor(0)
				state = Player.STATE_ENDED
			}
			listeners.toList().forEach {
				it.onMediaItemTransition(null, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
			}
		}
	}

	private class Fixture(
		val test: TestScope,
		val server: RecordingServer,
		val environment: SyncTestEnvironment
	) {
		val reachable = MutableStateFlow(true)
		val queued = mutableListOf<String>()
		val player = FakePlayer { test.currentTime }
		private val dispatcher = StandardTestDispatcher(test.testScheduler)
		val listener = ScrobbleExoListener(
			player = player.player,
			isReachable = reachable,
			sessionManager = environment.sessionManager,
			preferenceManager = environment.preferenceManager,
			queueScrobble = { songId, _ -> queued += songId },
			playerDispatcher = dispatcher,
			ioDispatcher = dispatcher,
			elapsedRealtime = { test.currentTime }
		)

		fun advance(ms: Long) {
			test.advanceTimeBy(ms)
			test.runCurrent()
		}

		fun start(songId: String = "a") {
			player.load(songId)
			player.setPlayWhenReady(true)
			player.ready()
			advance(1_000)
		}
	}

	private fun scenario(
		extensions: Set<ServerExtension> = setOf(ServerExtension.OPENSUBSONIC_PLAYBACK_REPORT),
		block: Fixture.() -> Unit
	) = SyncTestEnvironment().use { base ->
		val server = RecordingServer(base.sessionManager.api, extensions)
		SyncTestEnvironment(musicServer = server).use { environment ->
			runTest {
				val fixture = Fixture(this, server, environment)
				fixture.block()
				fixture.listener.release()
				fixture.advance(1_000)
			}
		}
	}

	private fun RecordingServer.states() = reports.map { it.songId to it.state }

	@Test
	fun startingASongIsOneReportAndNoNowPlayingScrobble() = scenario {
		start()

		assertEquals(listOf("a" to PLAYING), server.states())
		assertEquals(emptyList(), server.nowPlaying)
	}

	@Test
	fun nothingIsReportedWhileASongJustPlays() = scenario {
		start()
		advance(DURATION_MS / 2)

		assertEquals(1, server.reports.size)
	}

	@Test
	fun anHourOfMusicTakesOneReportAndOneScrobblePerSong() = scenario {
		start("song-0")
		repeat(14) { index ->
			advance(DURATION_MS - player.position)
			player.autoAdvance("song-${index + 1}")
		}
		advance(DURATION_MS - player.position)
		player.end()
		advance(1_000)

		assertEquals(15, server.reports.count { it.state == PLAYING })
		assertEquals(15, server.scrobbles.size)
		assertEquals("song-14" to STOPPED, server.states().last())
		assertEquals(31, server.requestCount)
	}

	@Test
	fun pauseAndResumeAreOneReportEach() = scenario {
		start()
		advance(20_000)
		player.setPlayWhenReady(false)
		advance(60_000)
		player.setPlayWhenReady(true)
		advance(1_000)

		assertEquals(listOf("a" to PLAYING, "a" to PAUSED, "a" to PLAYING), server.states())
		assertTrue(server.reports[1].positionMs in 20_000L..22_000L)
	}

	@Test
	fun rapidSeeksAreReportedOnceWithTheLastPosition() = scenario {
		start()
		listOf(60_000L, 90_000L, 30_000L, 120_000L).forEach {
			player.seekTo(it)
			advance(150)
		}
		advance(1_000)

		assertEquals(2, server.reports.size)
		assertTrue(server.reports.last().positionMs in 120_000L..121_000L)
	}

	@Test
	fun skippingThroughTheQueueOnlyReportsTheSongThatStays() = scenario {
		start()
		listOf("b", "c", "d").forEach {
			player.load(it)
			player.ready()
			advance(200)
		}
		advance(1_000)

		assertEquals(listOf("a" to PLAYING, "d" to PLAYING), server.states())
	}

	@Test
	fun aRepeatedSongIsReportedAgain() = scenario {
		start()
		advance(DURATION_MS - player.position)
		player.autoAdvance("a")
		advance(1_000)

		assertEquals(listOf("a" to PLAYING, "a" to PLAYING), server.states())
		assertTrue(server.reports.last().positionMs < 1_000)
	}

	@Test
	fun aSpeedChangeIsReported() = scenario {
		start()
		player.setSpeed(1.5f)
		advance(1_000)
		advance(60_000)

		assertEquals(2, server.reports.size)
	}

	@Test
	fun onlyALongRebufferIsReported() = scenario {
		start()
		player.rebuffer()
		advance(2_000)
		player.ready()
		advance(10_000)
		assertEquals(1, server.reports.size)

		player.rebuffer()
		advance(8_000)
		player.ready()
		advance(1_000)

		assertEquals(2, server.reports.size)
		assertTrue(server.reports.last().positionMs in 10_000L..13_000L)
	}

	@Test
	fun aStartWithoutAConnectionIsReportedOnceTheServerIsBack() = scenario {
		reachable.value = false
		start()
		advance(30_000)
		assertEquals(0, server.requestCount)

		reachable.value = true
		advance(1_000)

		assertEquals(listOf("a" to PLAYING), server.states())
		assertTrue(server.reports.single().positionMs > 30_000)
	}

	@Test
	fun aLostConnectionThatChangedNothingIsNotReported() = scenario {
		start()
		reachable.value = false
		advance(20_000)
		reachable.value = true
		advance(1_000)

		assertEquals(1, server.reports.size)
	}

	@Test
	fun aFailedReportIsRetried() = scenario {
		server.failNextReports = 1
		start()
		assertEquals(0, server.reports.size)
		advance(15_000)

		assertEquals(listOf("a" to PLAYING), server.states())
		assertTrue(server.reports.single().positionMs > 10_000)
	}

	@Test
	fun aQueueRestoredInThePausedStateIsNotReported() = scenario {
		player.load("a", positionMs = 40_000)
		player.ready()
		advance(5_000)

		assertEquals(0, server.requestCount)
	}

	@Test
	fun clearingTheQueueStopsTheSession() = scenario {
		start()
		advance(10_000)
		player.clear()
		advance(1_000)

		assertEquals(listOf("a" to PLAYING, "a" to STOPPED), server.states())
	}

	@Test
	fun releasingThePlayerStopsTheSession() = scenario {
		start()
		listener.release()
		advance(1_000)

		assertEquals(listOf("a" to PLAYING, "a" to STOPPED), server.states())
	}

	@Test
	fun serversWithoutReportsAreToldWhatIsPlayingOncePerStart() = scenario(extensions = emptySet()) {
		start("a")
		player.setPlayWhenReady(false)
		advance(1_000)
		player.setPlayWhenReady(true)
		player.seekTo(30_000)
		advance(DURATION_MS - player.position)
		player.autoAdvance("b")
		advance(5_000)

		assertEquals(emptyList(), server.reports)
		assertEquals(listOf("a", "b"), server.nowPlaying)
	}

	@Test
	fun serversWithoutReportsAreToldLaterWhenUnreachableAtTheStart() =
		scenario(extensions = emptySet()) {
			reachable.value = false
			start()
			assertEquals(emptyList(), server.nowPlaying)

			reachable.value = true
			advance(1_000)

			assertEquals(listOf("a"), server.nowPlaying)
		}

	@Test
	fun replayingAScrobbledSongFromTheStartScrobblesItAgain() = scenario {
		start()
		advance(DURATION_MS - player.position - 5_000)
		assertEquals(listOf("a"), server.scrobbles)

		player.seekTo(0)
		advance(DURATION_MS - 5_000)

		assertEquals(listOf("a", "a"), server.scrobbles)
	}

	@Test
	fun nothingIsScrobbledWhenScrobblingIsOff() = scenario {
		environment.preferenceManager.enableScrobbling = false
		start()
		advance(DURATION_MS - player.position)
		player.end()
		advance(1_000)

		assertEquals(emptyList(), server.scrobbles)
		assertEquals(emptyList(), queued)
	}

	private companion object {
		const val DURATION_MS = 240_000L
	}
}
