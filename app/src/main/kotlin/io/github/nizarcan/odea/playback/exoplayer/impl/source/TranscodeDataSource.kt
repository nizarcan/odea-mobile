/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer.impl.source

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.source.ProgressiveMediaExtractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput

/**
 * every stream the server hands us starts at a whole second and its timestamps restart near zero
 *
 * [openNext] decides where the next `open()` starts, and the extractor output shifts every sample
 * timestamp so the sample queue always sees one continuous absolute timeline
 *
 * [restartAt] is called on the playback thread while nothing is loading, everything else on the
 * loading thread
 */
@OptIn(UnstableApi::class)
internal class TranscodeStreamState(internal val durationUs: Long) {
	@Volatile
	internal var generation: Long = 0L
		private set

	// absolute time of the first sample of the current stream
	@Volatile
	internal var offsetUs: Long = 0L
		private set

	// where playback of the current stream was meant to begin
	@Volatile
	internal var startUs: Long = 0L
		private set

	// absolute time of the newest sample in the queue
	@Volatile
	internal var queuedUntilUs: Long = 0L
		private set

	@Volatile
	private var resumedAtUs: Long = C.TIME_UNSET

	@Volatile
	private var isRestart = true

	internal fun restartAt(positionUs: Long) {
		startUs = positionUs.coerceIn(0L, durationUs)
		queuedUntilUs = startUs
		isRestart = true
	}

	/** Returns the second to request. A load that broke off continues where the queue ends. */
	internal fun openNext(): Long {
		resumedAtUs = if (isRestart) C.TIME_UNSET else queuedUntilUs
		isRestart = false
		val seconds = queuedUntilUs / C.MICROS_PER_SECOND
		offsetUs = seconds * C.MICROS_PER_SECOND
		generation++
		return seconds
	}

	/**
	 * Returns whether the sample is needed. Streams start up to a second early, and a resumed one
	 * with audio that is queued already.
	 */
	internal fun onSample(timeUs: Long): Boolean {
		if (timeUs < startUs || (resumedAtUs != C.TIME_UNSET && timeUs <= resumedAtUs)) return false
		queuedUntilUs = maxOf(queuedUntilUs, timeUs)
		return true
	}
}

@OptIn(UnstableApi::class)
internal class TranscodeDataSourceFactory(
	private val upstreamFactory: DataSource.Factory,
	private val state: TranscodeStreamState
) : DataSource.Factory {

	override fun createDataSource(): DataSource =
		TranscodeDataSource(
			upstreamFactory.createDataSource(),
			state
		)
}

/**
 * translates ExoPlayer's byte-space reads into Subsonic `timeOffset` requests
 *
 * the server sends a transcoded stream with no length and no duration,
 * which makes ExoPlayer treat it as live and unseekable.
 *
 * ...unless if we request the stream with `estimateContentLength`,
 * which fakes a length to us and has a myriad of issues
 */
@OptIn(UnstableApi::class)
private class TranscodeDataSource(
	private val upstream: DataSource,
	private val state: TranscodeStreamState
) : BaseDataSource(/* isNetwork= */ true) {

	private var currentUri: Uri? = null
	private var opened = false

	override fun open(dataSpec: DataSpec): Long {
		val seconds = state.openNext()
		val uri =
			dataSpec.uri
				.buildUpon()
				.appendQueryParameter(PARAM_TRANSCODE, "1")
				.appendQueryParameter(PARAM_TIME_OFFSET, seconds.toString())
				.build()
		val request =
			dataSpec
				.buildUpon()
				.setUri(uri)
				.setPosition(0L)
				.setLength(C.LENGTH_UNSET.toLong())
				.build()

		transferInitializing(request)
		upstream.open(request)
		opened = true
		currentUri = uri
		transferStarted(request)

		// override what extractors would return here with unset
		return C.LENGTH_UNSET.toLong()
	}

	override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
		val bytesRead = upstream.read(buffer, offset, length)
		if (bytesRead > 0) {
			bytesTransferred(bytesRead)
		}
		return bytesRead
	}

	override fun getUri(): Uri? = currentUri ?: upstream.uri

	override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

	override fun close() {
		if (opened) {
			opened = false
			transferEnded()
		}
		upstream.close()
		currentUri = null
	}

	companion object {
		const val PARAM_TRANSCODE = "transcode"
		const val PARAM_TIME_OFFSET = "timeOffset"
	}
}

@OptIn(UnstableApi::class)
internal class OffsettingProgressiveMediaExtractor(
	private val delegate: ProgressiveMediaExtractor,
	private val state: TranscodeStreamState
) : ProgressiveMediaExtractor {
	private var wrappedOutput: OffsettingExtractorOutput? = null
	private var isInitialized = false
	private var streamPosition = 0L

	override fun init(
		dataReader: DataReader,
		uri: Uri,
		responseHeaders: Map<String, List<String>>,
		position: Long,
		length: Long,
		output: ExtractorOutput
	) {
		val wrapped = wrappedOutput ?: OffsettingExtractorOutput(output, state).also { wrappedOutput = it }
		streamPosition = position
		delegate.init(dataReader, uri, responseHeaders, /* position= */ 0L, length, wrapped)
		// a load that broke off continues with a new stream, not with the rest of the old one
		if (isInitialized) delegate.seek(/* position= */ 0L, state.offsetUs)
		isInitialized = true
	}

	override fun release() = delegate.release()

	override fun disableSeekingOnMp3Streams() = delegate.disableSeekingOnMp3Streams()

	override fun getCurrentInputPosition(): Long {
		val position = delegate.currentInputPosition
		return if (position == C.INDEX_UNSET.toLong()) position else streamPosition + position
	}

	override fun seek(position: Long, seekTimeUs: Long) =
		delegate.seek(/* position= */ 0L, seekTimeUs)

	override fun read(positionHolder: PositionHolder): Int = delegate.read(positionHolder)
}

@OptIn(UnstableApi::class)
private class OffsettingExtractorOutput(
	private val delegate: ExtractorOutput,
	private val state: TranscodeStreamState
) : ExtractorOutput {
	private val trackOutputs = HashMap<Int, OffsettingTrackOutput>()
	private val seekMap = RestartingSeekMap(state)

	override fun track(id: Int, type: Int): TrackOutput =
		trackOutputs.getOrPut(id) { OffsettingTrackOutput(delegate.track(id, type), state) }

	override fun endTracks() = delegate.endTracks()

	override fun seekMap(seekMap: SeekMap) = delegate.seekMap(this.seekMap)
}

/**
 * makes `ProgressiveMediaPeriod` seek inside its buffer where it can
 *
 * it only asks for seek points when it has to start a new load, which is how the next `open()`
 * learns that it is a seek and where it goes
 */
@OptIn(UnstableApi::class)
private class RestartingSeekMap(private val state: TranscodeStreamState) : SeekMap {
	override fun isSeekable(): Boolean = true

	override fun getDurationUs(): Long = state.durationUs

	override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
		state.restartAt(timeUs)
		return SeekMap.SeekPoints(SeekPoint(timeUs, /* position= */ 0L))
	}
}

@OptIn(UnstableApi::class)
private class OffsettingTrackOutput(
	private val delegate: TrackOutput,
	private val state: TranscodeStreamState
) : TrackOutput {
	private var mappedGeneration = Long.MIN_VALUE
	private var firstSampleTimeUs = C.TIME_UNSET

	override fun format(format: Format) = delegate.format(format)

	override fun durationUs(durationUs: Long) = delegate.durationUs(durationUs)

	override fun sampleData(
		input: DataReader,
		length: Int,
		allowEndOfInput: Boolean,
		sampleDataPart: Int
	): Int = delegate.sampleData(input, length, allowEndOfInput, sampleDataPart)

	override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) =
		delegate.sampleData(data, length, sampleDataPart)

	override fun sampleMetadata(
		timeUs: Long,
		flags: Int,
		size: Int,
		offset: Int,
		cryptoData: TrackOutput.CryptoData?
	) {
		val absoluteTimeUs = mapTimestamp(timeUs)
		if (state.onSample(absoluteTimeUs)) {
			delegate.sampleMetadata(absoluteTimeUs, flags, size, offset, cryptoData)
		}
	}

	private fun mapTimestamp(timeUs: Long): Long {
		if (timeUs == C.TIME_UNSET) {
			return timeUs
		}
		val generation = state.generation
		if (generation != mappedGeneration) {
			mappedGeneration = generation
			firstSampleTimeUs = timeUs
		}
		return if (firstSampleTimeUs == C.TIME_UNSET) {
			timeUs
		} else {
			state.offsetUs + (timeUs - firstSampleTimeUs)
		}
	}
}
