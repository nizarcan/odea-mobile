/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal data class BufferBudget(val bytes: Int, val backBuffer: Duration) {
	companion object {
		private const val MIB = 1024 * 1024

		fun forDevice(context: Context): BufferBudget {
			val activityManager = context.getSystemService(ActivityManager::class.java)
			return of(activityManager.isLowRamDevice, activityManager.memoryClass)
		}

		fun of(isLowRamDevice: Boolean, heapMegabytes: Int): BufferBudget {
			val isTight = isLowRamDevice || heapMegabytes <= 128
			return BufferBudget(
				bytes = if (isTight) 16 * MIB else (heapMegabytes / 8).coerceIn(16, 32) * MIB,
				backBuffer = if (isTight) 30.seconds else 60.seconds
			)
		}
	}
}

/**
 * Downloads a song in one go instead of topping up a small buffer all the time, so the radio can
 * sleep in between.
 *
 * The back buffer counts towards the [budget] and can fill it on its own for high resolution
 * files. The minimum duration therefore takes precedence over the size, or playback would starve,
 * up to twice the budget.
 * The next song only gets a head start until the current one is almost over, because it may still
 * be skipped.
 */
@OptIn(UnstableApi::class)
internal class SongLoadControl private constructor(
	private val budget: BufferBudget,
	private val allocator: DefaultAllocator
) : DefaultLoadControl(
	allocator,
	/* minBufferMs= */ MIN_BUFFER.inWholeMilliseconds.toInt(),
	/* minBufferForLocalPlaybackMs= */ MIN_BUFFER.inWholeMilliseconds.toInt(),
	/* maxBufferMs= */ 10.minutes.inWholeMilliseconds.toInt(),
	/* maxBufferForLocalPlaybackMs= */ 64_000,
	/* bufferForPlaybackMs= */ 2_500,
	/* bufferForPlaybackForLocalPlaybackMs= */ 2_500,
	/* bufferForPlaybackAfterRebufferMs= */ 5_000,
	/* bufferForPlaybackAfterRebufferForLocalPlaybackMs= */ 5_000,
	/* targetBufferBytes= */ budget.bytes,
	/* prioritizeTimeOverSizeThresholds= */ true,
	/* prioritizeTimeOverSizeThresholdsForLocalPlayback= */ true,
	/* backBufferDurationMs= */ budget.backBuffer.inWholeMilliseconds.toInt(),
	/* retainBackBufferFromKeyframe= */ true
) {
	constructor(budget: BufferBudget) : this(
		budget,
		DefaultAllocator(/* trimOnReset= */ true, C.DEFAULT_BUFFER_SEGMENT_SIZE)
	)

	override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
		// negative while the song being loaded has not started yet
		val timeToStartUs = -parameters.playbackPositionUs
		val headStartUs = parameters.bufferedDurationUs - timeToStartUs
		val canWait = timeToStartUs > MIN_BUFFER.inWholeMicroseconds * parameters.playbackSpeed
		if (canWait && headStartUs >= HEAD_START.inWholeMicroseconds) return false

		val isTooLarge = allocator.totalBytesAllocated >= 2L * budget.bytes
		if (isTooLarge && parameters.bufferedDurationUs >= HEAD_START.inWholeMicroseconds) return false

		return super.shouldContinueLoading(parameters)
	}

	private companion object {
		val MIN_BUFFER = 45.seconds
		val HEAD_START = 10.seconds
	}
}
