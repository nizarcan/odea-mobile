/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer.impl.source

import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.LoadingInfo
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.source.MediaSource.MediaSourceCaller
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.trackselection.FixedTrackSelection
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nizarcan.odea.playback.exoplayer.BufferBudget
import io.github.nizarcan.odea.playback.exoplayer.SongLoadControl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.min

/**
 * The fake server sends MP3 frames that contain their position in the song, so each sample can be
 * checked against the time the player gives it.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class TimeOffsetMediaSourceTest {
	private data class Sample(val timeUs: Long, val frame: Int)

	private val thread = HandlerThread("playback").apply { start() }
	private val handler = Handler(thread.looper)
	private val context = InstrumentationRegistry.getInstrumentation().targetContext
	private val requestedSeconds = CopyOnWriteArrayList<Int>()

	/** Where the server closes the stream early, in seconds of the song. */
	@Volatile
	private var endsAtSecond = SONG_SECONDS

	/** Where the connection breaks once, in seconds of the song. */
	@Volatile
	private var breaksAtSecond = Int.MAX_VALUE

	private inner class FakeTranscoder : BaseDataSource(/* isNetwork= */ true) {
		private var frame = 0
		private var pending = ByteArray(0)
		private var uri: Uri? = null

		override fun open(dataSpec: DataSpec): Long {
			uri = dataSpec.uri
			val second = dataSpec.uri.getQueryParameter("timeOffset")!!.toInt()
			requestedSeconds += second
			frame = (second * 1_000_000L / FRAME_US).toInt()
			pending = ByteArray(0)
			return C.LENGTH_UNSET.toLong()
		}

		override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
			if (length == 0) return 0
			if (pending.isEmpty()) {
				val second = frame * FRAME_US / 1_000_000
				if (second >= breaksAtSecond) {
					breaksAtSecond = Int.MAX_VALUE
					throw IOException("connection reset")
				}
				if (second >= endsAtSecond) return C.RESULT_END_OF_INPUT
				pending = mp3Frame(frame++)
			}
			val count = min(length, pending.size)
			pending.copyInto(buffer, offset, 0, count)
			pending = pending.copyOfRange(count, pending.size)
			return count
		}

		override fun getUri(): Uri? = uri

		override fun close() = Unit
	}

	private fun mp3Frame(index: Int) = ByteArray(FRAME_BYTES).also { frame ->
		// MPEG 1 layer 3, 128 kbit/s, 48 kHz, stereo
		byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x94.toByte(), 0x00).copyInto(frame)
		repeat(4) { frame[100 + it] = (index shr (7 * it) and 0x7F).toByte() }
	}

	private fun <T> onPlaybackThread(block: () -> T): T {
		val task = FutureTask(block)
		handler.post(task)
		return task.get(20, TimeUnit.SECONDS)
	}

	private fun waitUntil(condition: () -> Boolean) {
		val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
		while (!onPlaybackThread(condition)) {
			check(System.nanoTime() < deadline) { "timed out, requests: $requestedSeconds" }
			Thread.sleep(5)
		}
	}

	private fun createSource() = TimeOffsetMediaSource(
		mediaItem = MediaItem.fromUri("odea://song/1"),
		durationUs = SONG_SECONDS * 1_000_000L,
		dataSourceFactory = DataSource.Factory { FakeTranscoder() },
		extractorsFactory = { arrayOf(Mp3Extractor()) }
	)

	private inner class Playback(startUs: Long) {
		private val source = createSource()
		private val caller = MediaSourceCaller { _, _ -> }
		private lateinit var period: MediaPeriod
		private lateinit var stream: SampleStream
		private var isPrepared = false

		@Volatile
		private var loadUntilUs = 0L
		private var positionUs = startUs

		val startedAtUs: Long

		init {
			onPlaybackThread {
				source.prepareSource(
					caller, PlayerId.UNSET, DefaultBandwidthMeter.getSingletonInstance(context)
				)
				period = source.createPeriod(
					MediaPeriodId(Any()), DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE), startUs
				)
				period.prepare(object : MediaPeriod.Callback {
					override fun onPrepared(mediaPeriod: MediaPeriod) {
						isPrepared = true
					}

					override fun onContinueLoadingRequested(source: MediaPeriod) = load()
				}, startUs)
			}
			waitUntil { isPrepared }
			startedAtUs = onPlaybackThread {
				val streams = arrayOfNulls<SampleStream>(1)
				val selections = arrayOf<ExoTrackSelection?>(FixedTrackSelection(period.trackGroups[0], 0))
				period.selectTracks(selections, BooleanArray(1), streams, BooleanArray(1), startUs)
					.also { stream = streams[0]!! }
			}
		}

		private fun load() {
			if (!isPrepared) return
			val nextUs = period.nextLoadPositionUs
			if (nextUs != C.TIME_END_OF_SOURCE && nextUs < loadUntilUs) {
				period.continueLoading(LoadingInfo.Builder().setPlaybackPositionUs(0).build())
			}
		}

		fun bufferUntil(second: Int) {
			loadUntilUs = second * 1_000_000L
			waitUntil {
				load()
				val bufferedUs = period.bufferedPositionUs
				bufferedUs == C.TIME_END_OF_SOURCE || bufferedUs >= loadUntilUs
			}
		}

		fun seekTo(positionUs: Long): Long = onPlaybackThread {
			this.positionUs = positionUs
			period.seekToUs(positionUs)
		}

		fun discardBefore(positionUs: Long) = onPlaybackThread { period.discardBuffer(positionUs, true) }

		/** Reads the next [count] samples, or less when the song ends. */
		fun read(count: Int): List<Sample> {
			val samples = mutableListOf<Sample>()
			var hasEnded = false
			val formatHolder = FormatHolder()
			val buffer = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)
			waitUntil {
				loadUntilUs = maxOf(loadUntilUs, positionUs + 10_000_000L)
				load()
				while (samples.size < count && !hasEnded) {
					buffer.clear()
					when (stream.readData(formatHolder, buffer, 0)) {
						C.RESULT_NOTHING_READ -> break
						C.RESULT_BUFFER_READ -> if (buffer.isEndOfStream) hasEnded = true else {
							val data = buffer.data!!
							val frame = (0 until 4).sumOf { data.get(100 + it).toInt() shl (7 * it) }
							samples += Sample(buffer.timeUs, frame)
							positionUs = buffer.timeUs
						}
					}
				}
				samples.size == count || hasEnded
			}
			return samples
		}

		fun release() = onPlaybackThread {
			source.releasePeriod(period)
			source.releaseSource(caller)
		}
	}

	private fun play(startUs: Long = 0L, block: Playback.() -> Unit) {
		val playback = Playback(startUs)
		try {
			playback.block()
		} finally {
			playback.release()
		}
	}

	private fun assertStartsAt(positionUs: Long, samples: List<Sample>) {
		assertTrue("$positionUs: $samples", abs(samples.first().timeUs - positionUs) <= 2 * FRAME_US)
		assertInSync(samples)
	}

	private fun assertInSync(samples: List<Sample>) {
		samples.forEach {
			assertTrue("$it", abs(it.timeUs - it.frame * FRAME_US) <= FRAME_US)
		}
		samples.zipWithNext { previous, next ->
			assertEquals("$previous $next", previous.frame + 1, next.frame)
		}
	}

	@After
	fun tearDown() {
		thread.quitSafely()
	}

	@Test
	fun seeksInsideTheBufferSendNoRequest() = play {
		bufferUntil(60)
		read(200)

		for (positionUs in listOf(30_300_000L, 10_000_000L, 55_700_000L, 0L)) {
			assertEquals(positionUs, seekTo(positionUs))
			assertStartsAt(positionUs, read(50))
		}
		assertEquals(listOf(0), requestedSeconds)
	}

	@Test
	fun seeksOutsideTheBufferRequestANewStream() = play {
		bufferUntil(20)

		assertEquals(100_700_000L, seekTo(100_700_000L))
		assertStartsAt(100_700_000L, read(50))
		assertEquals(listOf(0, 100), requestedSeconds)

		bufferUntil(130)
		seekTo(125_000_000L)
		assertStartsAt(125_000_000L, read(50))
		assertEquals(listOf(0, 100), requestedSeconds)

		seekTo(50_000_000L)
		assertStartsAt(50_000_000L, read(50))
		assertEquals(listOf(0, 100, 50), requestedSeconds)
	}

	@Test
	fun aDiscardedBackBufferIsRequestedAgain() = play {
		bufferUntil(60)
		seekTo(50_000_000L)
		read(10)
		discardBefore(40_000_000L)

		seekTo(42_000_000L)
		assertStartsAt(42_000_000L, read(10))
		assertEquals(listOf(0), requestedSeconds)

		seekTo(20_000_000L)
		assertStartsAt(20_000_000L, read(10))
		assertEquals(listOf(0, 20), requestedSeconds)
	}

	@Test
	fun startingInTheMiddleTakesOneRequest() = play(startUs = 40_700_000L) {
		assertEquals(40_700_000L, startedAtUs)
		assertStartsAt(40_700_000L, read(100))
		assertEquals(listOf(40), requestedSeconds)
	}

	@Test
	fun rapidSeeksEndUpAtTheLastPosition() = play {
		bufferUntil(5)
		for (second in listOf(60, 120, 90, 150)) seekTo(second * 1_000_000L)

		assertStartsAt(150_000_000L, read(50))
		assertEquals(150, requestedSeconds.last())
	}

	@Test
	fun aBrokenConnectionContinuesWhereItBroke() = play {
		breaksAtSecond = 30
		val samples = read((60_000_000 / FRAME_US).toInt())

		val (before, after) = samples.partition { it.frame * FRAME_US < 30_000_000L }
		assertStartsAt(0L, before.distinctBy { it.frame })
		assertInSync(after)
		// streams start at whole seconds, so the frame at the seam can be there twice
		assertTrue("${before.takeLast(3)}", before.size - before.distinctBy { it.frame }.size <= 1)
		samples.zipWithNext { previous, next -> assertTrue("$previous $next", next.timeUs > previous.timeUs) }
		assertEquals(2, requestedSeconds.size)
		assertTrue("$requestedSeconds", requestedSeconds.last() in 29..30)
	}

	@Test
	fun aFullyLoadedSongNeverNeedsAnotherRequest() = play {
		bufferUntil(SONG_SECONDS)
		for (second in listOf(170, 3, 90)) {
			seekTo(second * 1_000_000L)
			assertStartsAt(second * 1_000_000L, read(20))
		}
		seekTo(178_000_000L)
		assertInSync(read(Int.MAX_VALUE))
		assertEquals(listOf(0), requestedSeconds)
	}

	@Test
	fun seekingPastAStreamThatEndedEarlyRequestsTheRest() = play {
		endsAtSecond = 30
		bufferUntil(SONG_SECONDS)
		endsAtSecond = SONG_SECONDS

		seekTo(100_000_000L)
		assertStartsAt(100_000_000L, read(50))
		assertEquals(listOf(0, 100), requestedSeconds)
	}

	@Test
	fun aRealPlayerPlaysFromEachPosition() {
		val player = onPlaybackThread {
			ExoPlayer.Builder(context)
				.setLooper(thread.looper)
				.setLoadControl(SongLoadControl(BufferBudget.forDevice(context)))
				.build()
				.apply {
					volume = 0f
					setMediaSource(createSource(), /* startPositionMs= */ 40_700L)
					prepare()
					play()
				}
		}
		fun assertPlaysFrom(positionMs: Long) {
			waitUntil {
				player.playerError?.let { throw it }
				player.isPlaying && player.currentPosition >= positionMs + 500
			}
			val position = onPlaybackThread { player.currentPosition }
			assertTrue("$position instead of $positionMs", position in positionMs..positionMs + 3_000)
		}

		try {
			assertPlaysFrom(40_700)
			waitUntil { !player.isLoading }
			for (positionMs in listOf(60_000L, 45_000L, 150_000L)) {
				onPlaybackThread { player.seekTo(positionMs) }
				assertPlaysFrom(positionMs)
			}
			assertEquals(listOf(40), requestedSeconds)

			onPlaybackThread { player.seekTo(10_000L) }
			assertPlaysFrom(10_000)
			assertEquals(listOf(40, 10), requestedSeconds)

			onPlaybackThread { player.seekTo(SONG_SECONDS * 1_000L - 1_500) }
			waitUntil { player.playbackState == Player.STATE_ENDED }
		} finally {
			onPlaybackThread { player.release() }
		}
	}

	private companion object {
		const val SONG_SECONDS = 180
		const val FRAME_BYTES = 384
		const val FRAME_US = 24_000L
	}
}
