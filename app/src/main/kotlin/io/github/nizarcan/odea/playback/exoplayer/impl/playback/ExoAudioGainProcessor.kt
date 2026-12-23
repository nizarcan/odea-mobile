/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer.impl.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.nizarcan.odea.domain.model.DomainReplayGain
import io.github.nizarcan.odea.domain.model.settings.ReplayGainMode
import io.github.nizarcan.odea.util.decibelsToLinear
import io.github.nizarcan.odea.util.effectiveGainAndPeak
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min

@UnstableApi
class ExoAudioGainProcessor : BaseAudioProcessor() {
	private companion object {
		const val DEFAULT_GAIN_DB = 0f
	}

	private var replayGainMetadata: DomainReplayGain? = null
	private var isReplayGainActive = false
	private var activePeak: Float? = null

	@Volatile
	private var cachedLinearVolume: Float = 1.0f

	private fun recomputeLinearVolume() {
		cachedLinearVolume = if (!isReplayGainActive) {
			ampValue.decibelsToLinear()
		} else {
			val linear = (volume + rgAmpValue).decibelsToLinear()
			val peak = activePeak
			if (preventClipping && peak != null && peak > 0f) min(linear, 1f / peak) else linear
		}
	}

	private var volume = DEFAULT_GAIN_DB
		set(value) {
			if (field != value) {
				field = value
				recomputeLinearVolume()
			}
		}

	var rgAmpValue = 0f
		set(value) {
			if (field != value) {
				field = value
				recomputeLinearVolume()
			}
		}

	var ampValue = 0f
		set(value) {
			if (field != value) {
				field = value
				recomputeLinearVolume()
			}
		}

	var preventClipping = false
		set(value) {
			if (field != value) {
				field = value
				recomputeLinearVolume()
			}
		}

	fun applyGainMode(mode: ReplayGainMode) {
		if (mode == ReplayGainMode.Off) {
			resetGain()
			return
		}
		val values = replayGainMetadata?.effectiveGainAndPeak(mode)
		if (values != null) {
			isReplayGainActive = true
			activePeak = values.second
			volume = values.first
		} else {
			isReplayGainActive = false
			activePeak = null
			volume = DEFAULT_GAIN_DB
		}
		recomputeLinearVolume()
	}

	fun setReplayGainMetadata(metadata: DomainReplayGain?) {
		replayGainMetadata = metadata
		if (metadata == null) {
			isReplayGainActive = false
			activePeak = null
			volume = DEFAULT_GAIN_DB
		}
		recomputeLinearVolume()
	}

	fun resetGain() {
		replayGainMetadata = null
		isReplayGainActive = false
		activePeak = null
		volume = DEFAULT_GAIN_DB
		recomputeLinearVolume()
	}

	override fun isActive(): Boolean {
		return super.isActive() && (abs(cachedLinearVolume - 1.0f) > 0.0001f)
	}

	override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
		if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
			inputAudioFormat.encoding == C.ENCODING_PCM_32BIT ||
			inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
			return inputAudioFormat
		}
		throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
	}

	override fun queueInput(inputBuffer: ByteBuffer) {
		val position = inputBuffer.position()
		val limit = inputBuffer.limit()
		val size = limit - position
		val outputBuffer = replaceOutputBuffer(size)

		inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
		outputBuffer.order(ByteOrder.LITTLE_ENDIAN)

		val computedVolume = cachedLinearVolume

		if (abs(computedVolume - 1.0f) < 0.0001f) {
			outputBuffer.put(inputBuffer)
			outputBuffer.flip()
			return
		}

		when (inputAudioFormat.encoding) {
			C.ENCODING_PCM_16BIT -> {
				var i = position
				val end = limit - 1
				while (i < end) {
					val sample = inputBuffer.getShort(i)
					val scaled = (sample * computedVolume)
						.toInt()
						.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
						.toShort()
					outputBuffer.putShort(scaled)
					i += 2
				}
				inputBuffer.position(i)
			}
			C.ENCODING_PCM_32BIT -> {
				val volumeDouble = computedVolume.toDouble()
				var i = position
				val end = limit - 3
				while (i < end) {
					val sample = inputBuffer.getInt(i)
					val scaled = (sample * volumeDouble)
						.toLong()
						.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
						.toInt()
					outputBuffer.putInt(scaled)
					i += 4
				}
				inputBuffer.position(i)
			}
			C.ENCODING_PCM_FLOAT -> {
				var i = position
				val end = limit - 3
				while (i < end) {
					val sample = inputBuffer.getFloat(i)
					outputBuffer.putFloat(sample * computedVolume)
					i += 4
				}
				inputBuffer.position(i)
			}
			else -> {
				throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
			}
		}
		outputBuffer.flip()
	}
}
