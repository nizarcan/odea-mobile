/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.component.common

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp

private const val BAR_COUNT = 5

@Composable
fun Waveform(
	modifier: Modifier = Modifier,
	isPlaying: Boolean
) {
	val barColor = MaterialTheme.colorScheme.onSurface
	val barFractions: List<State<Float>>? = if (isPlaying) {
		val transition = rememberInfiniteTransition(label = "waveform")
		List(BAR_COUNT) { index ->
			transition.animateFloat(
				initialValue = 0.2f,
				targetValue = 1f,
				animationSpec = infiniteRepeatable(
					animation = tween(
						durationMillis = 400 + (index * 150),
						easing = FastOutSlowInEasing
					),
					repeatMode = RepeatMode.Reverse
				),
				label = "bar_$index"
			)
		}
	} else {
		null
	}

	// 5 bars * 3dp + 4 gaps * 2dp = 23dp wide, 18dp tall
	Canvas(modifier = modifier.size(width = 23.dp, height = 18.dp)) {
		val barWidth = 3.dp.toPx()
		val gap = 2.dp.toPx()
		val corner = CornerRadius(barWidth / 2f, barWidth / 2f)

		for (index in 0 until BAR_COUNT) {
			val fraction = barFractions?.get(index)?.value ?: 0.2f
			val barHeight = (size.height * fraction).coerceAtLeast(barWidth)
			val left = index * (barWidth + gap)
			val top = (size.height - barHeight) / 2f
			drawRoundRect(
				color = barColor,
				topLeft = Offset(left, top),
				size = Size(barWidth, barHeight),
				cornerRadius = corner
			)
		}
	}
}
