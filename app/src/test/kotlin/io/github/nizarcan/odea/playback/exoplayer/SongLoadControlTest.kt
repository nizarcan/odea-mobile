/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.upstream.Allocation
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class SongLoadControlTest {
	private data class Outcome(
		val bursts: Int,
		val stalledTicks: Int,
		val peakBytes: Long,
		val mostSongsAhead: Int
	)

	private val timeline = SinglePeriodTimeline(
		C.TIME_UNSET, true, false, false, null, MediaItem.Builder().setMediaId("song").build()
	)
	private val periodId = MediaPeriodId(timeline.getUidOfPeriod(0))
	private val budget = BufferBudget.of(isLowRamDevice = false, heapMegabytes = 256)

	/** Plays [songs] in a row while a 6 MiB/s connection loads whenever the control allows it. */
	private fun play(
		control: LoadControl,
		kilobitsPerSecond: Int,
		songs: Int = 6,
		songSeconds: Int = 240,
		playedSeconds: Int = songs * songSeconds
	): Outcome {
		val player = PlayerId.UNSET
		control.onPrepared(player)
		control.onTracksSelected(
			parameters(0, 0, isRebuffering = false), TrackGroupArray.EMPTY, emptyArray()
		)
		val allocator = control.getAllocator(player)
		val allocations = ArrayDeque<Allocation>()

		val bytesPerSecond = kilobitsPerSecond * 125.0
		val segmentUs = C.DEFAULT_BUFFER_SEGMENT_SIZE / bytesPerSecond * 1_000_000
		val songUs = songSeconds * 1_000_000L
		val endUs = songs * songUs
		val backBufferUs = control.getBackBufferDurationUs(player)
		val segmentsPerTick = 6 * 1024 * 1024 / C.DEFAULT_BUFFER_SEGMENT_SIZE / TICKS_PER_SECOND

		var positionUs = 0L
		var loadedUs = 0.0
		var releasedUs = 0.0
		var bursts = 0
		var wasLoading = false
		var stalledTicks = 0
		var peakBytes = 0L
		var mostSongsAhead = 0
		var ticks = 0

		while (positionUs < playedSeconds * 1_000_000L) {
			check(ticks++ < playedSeconds * TICKS_PER_SECOND * 2) { "playback is stuck" }

			var isLoading = false
			for (segment in 0 until segmentsPerTick) {
				if (loadedUs >= endUs) break
				val songStartUs = (loadedUs / songUs).toLong() * songUs
				val state = parameters(
					playbackPositionUs = positionUs - songStartUs,
					bufferedDurationUs = (loadedUs - positionUs).toLong(),
					isRebuffering = false
				)
				if (!control.shouldContinueLoading(state)) break
				allocations += allocator.allocate()
				loadedUs += segmentUs
				isLoading = true
			}
			if (isLoading && !wasLoading) bursts++
			wasLoading = isLoading
			peakBytes = max(peakBytes, allocations.size.toLong() * C.DEFAULT_BUFFER_SEGMENT_SIZE)
			mostSongsAhead = max(
				mostSongsAhead,
				((min(loadedUs, endUs - 1.0) - 15_000_000) / songUs).toInt() - (positionUs / songUs).toInt()
			)

			val tickUs = 1_000_000L / TICKS_PER_SECOND
			if (loadedUs - positionUs >= min(tickUs, endUs - positionUs)) positionUs += tickUs else stalledTicks++
			while (releasedUs + segmentUs < positionUs - backBufferUs) {
				allocator.release(allocations.removeFirst())
				releasedUs += segmentUs
			}
		}
		return Outcome(bursts, stalledTicks, peakBytes, mostSongsAhead)
	}

	private fun parameters(playbackPositionUs: Long, bufferedDurationUs: Long, isRebuffering: Boolean) =
		LoadControl.Parameters(
			PlayerId.UNSET, timeline, periodId, playbackPositionUs, bufferedDurationUs,
			/* playbackSpeed= */ 1f, /* playWhenReady= */ true, isRebuffering, C.TIME_UNSET, C.TIME_UNSET
		)

	private fun previousControl() = DefaultLoadControl.Builder()
		.setBufferDurationsMs(32_000, 64_000, 2_500, 5_000)
		.setBackBuffer(10_000, true)
		.build()

	@Test
	fun flacSongsLoadInFewBursts() {
		val before = play(previousControl(), kilobitsPerSecond = 1_000)
		val after = play(SongLoadControl(budget), kilobitsPerSecond = 1_000)
		println("BURSTS flac before=$before after=$after")

		assertEquals(0, after.stalledTicks)
		assertTrue(after.bursts <= 12, "$after")
		assertTrue(before.bursts >= 3 * after.bursts, "$before $after")
		assertTrue(after.peakBytes <= budget.bytes + C.DEFAULT_BUFFER_SEGMENT_SIZE, "$after")
	}

	@Test
	fun compressedSongsAreNotLoadedFarAhead() {
		val before = play(previousControl(), kilobitsPerSecond = 192)
		val after = play(SongLoadControl(budget), kilobitsPerSecond = 192)
		println("BURSTS lossy before=$before after=$after")

		assertEquals(0, after.stalledTicks)
		assertTrue(after.bursts <= 12, "$after")
		assertEquals(1, after.mostSongsAhead)
	}

	@Test
	fun highResolutionFilesKeepPlayingWhenTheBackBufferFillsTheBudget() {
		for (kilobits in listOf(3_000, 5_500, 9_200)) {
			val after = play(SongLoadControl(budget), kilobits, songs = 2)
			println("BURSTS hires $kilobits before=${play(previousControl(), kilobits, songs = 2)} after=$after")

			assertEquals(0, after.stalledTicks, "$kilobits kbit/s")
			// 60 seconds behind and 10 ahead of the playback position are always kept
			val neededBytes = 70L * kilobits * 125
			assertTrue(after.peakBytes <= max(2L * budget.bytes, neededBytes) + 1024 * 1024, "$after")
		}
	}

	@Test
	fun theNextSongGetsAHeadStartWhileTheCurrentOnePlays() {
		val control = SongLoadControl(budget)
		control.onPrepared(PlayerId.UNSET)
		fun canLoad(secondsToStart: Int, loadedSeconds: Int) = control.shouldContinueLoading(
			parameters(
				playbackPositionUs = -secondsToStart * 1_000_000L,
				bufferedDurationUs = (secondsToStart + loadedSeconds) * 1_000_000L,
				isRebuffering = false
			)
		)
		control.shouldContinueLoading(parameters(0, 0, isRebuffering = false))

		assertTrue(canLoad(secondsToStart = 180, loadedSeconds = 5))
		assertEquals(false, canLoad(secondsToStart = 180, loadedSeconds = 10))
		assertTrue(canLoad(secondsToStart = 40, loadedSeconds = 10))
	}

	@Test
	fun smallHeapsGetASmallerBudget() {
		val mib = 1024 * 1024
		assertEquals(BufferBudget(32 * mib, 60.seconds), BufferBudget.of(false, 512))
		assertEquals(BufferBudget(24 * mib, 60.seconds), BufferBudget.of(false, 192))
		assertEquals(BufferBudget(16 * mib, 30.seconds), BufferBudget.of(false, 128))
		assertEquals(BufferBudget(16 * mib, 30.seconds), BufferBudget.of(true, 256))
	}

	private companion object {
		const val TICKS_PER_SECOND = 4
	}
}
