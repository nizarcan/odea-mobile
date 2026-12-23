/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.nowPlaying.component.controls

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import io.github.nizarcan.odea.domain.model.settings.NowPlayingSliderStyle
import io.github.nizarcan.odea.domain.playback.chapterTickFractions
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.ui.component.common.SlimSlider
import io.github.nizarcan.odea.ui.component.common.SpermSlider
import io.github.nizarcan.odea.ui.component.common.SpermSliderDefaults

/**
 * The player's seek bar. For audiobooks it is the whole book bar: position and duration are book
 * time across all files, and chapter starts can be marked with [ticks] (fractions 0..1). When no
 * ticks are supplied for a book, they are derived from the current audiobook state.
 */
@Composable
fun NowPlayingProgressBar(ticks: List<Float> = emptyList()) {
	val preferenceManager = koinInject<PreferenceManager>()
	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()
	val audiobookState by player.audiobookState.collectAsStateWithLifecycle()
	val isBook = audiobookState.isBook
	val trackProgress by player.progress.collectAsStateWithLifecycle()
	val bookPosition by player.bookPosition.collectAsStateWithLifecycle()
	val progress = if (isBook) audiobookState.bookProgressAt(bookPosition) else trackProgress
	val enabled = playerState.currentSong != null
	val sliderState = rememberSliderState(value = progress)

	// While a book is being dragged the position follows the finger and is only committed on
	// release, so the playback progress updates cannot move the thumb mid gesture.
	var isSeeking by remember { mutableStateOf(false) }
	val onValueChange: (Float) -> Unit = { value ->
		sliderState.value = value
		if (isBook) {
			isSeeking = true
		} else {
			player.seek(value)
		}
	}
	val onValueChangeFinished: () -> Unit = {
		if (isBook) {
			isSeeking = false
			player.seekToBook(sliderState.value)
		}
	}

	LaunchedEffect(progress, playerState.isPaused, isSeeking) {
		if (!isBook || !isSeeking) {
			sliderState.value = progress
		}
	}

	BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
		val minSpacing = if (maxWidth > 0.dp) 4f / maxWidth.value else 0f
		val tickFractions = remember(
			ticks,
			isBook,
			audiobookState.chapters,
			audiobookState.bookDuration,
			minSpacing
		) {
			when {
				ticks.isNotEmpty() -> ticks
				isBook -> chapterTickFractions(
					chapters = audiobookState.chapters,
					bookDuration = audiobookState.bookDuration,
					minSpacing = minSpacing
				)

				else -> emptyList()
			}
		}

		when (preferenceManager.nowPlayingSliderStyle) {
			NowPlayingSliderStyle.Flat -> {
				SliderWithTicks(
					ticks = tickFractions,
					horizontalPadding = 16.dp,
					trackInset = 10.dp
				) {
					Slider(
						state = sliderState,
						onValueChange = onValueChange,
						onValueChangeFinished = onValueChangeFinished,
						modifier = Modifier.padding(horizontal = 16.dp),
						enabled = enabled
					)
				}
			}

			NowPlayingSliderStyle.Squiggly, NowPlayingSliderStyle.Yoyo -> {
				val isYoyo = preferenceManager.nowPlayingSliderStyle == NowPlayingSliderStyle.Yoyo
				SliderWithTicks(
					ticks = tickFractions,
					horizontalPadding = if (isYoyo) 7.dp else 14.dp,
					trackInset = if (isYoyo) 10.dp else 2.dp
				) {
					SpermSlider(
						state = sliderState,
						onValueChange = onValueChange,
						onValueChangeFinished = onValueChangeFinished,
						modifier = Modifier.padding(horizontal = if (isYoyo) 7.dp else 14.dp),
						thumb = {
							SliderDefaults.Thumb(
								enabled = playerState.currentSong != null,
								thumbSize = if (isYoyo) DpSize(20.dp, 20.dp) else DpSize(4.dp, 32.dp),
								interactionSource = remember { MutableInteractionSource() }
							)
						},
						track = { sliderState ->
							SpermSliderDefaults.Track(
								sliderState = sliderState,
								gapSize = if (isYoyo) 0.dp else 6.dp,
								wavelength = if (isYoyo) 32.dp else 26.dp,
								amplitude = { if (!playerState.isPaused) 1f else 0f }
							)
						},
						enabled = enabled
					)
				}
			}

			NowPlayingSliderStyle.Slim -> {
				SliderWithTicks(
					ticks = tickFractions,
					horizontalPadding = 16.dp,
					trackInset = 0.dp
				) {
					SlimSlider(
						state = sliderState,
						onValueChange = onValueChange,
						onValueChangeFinished = onValueChangeFinished,
						modifier = Modifier.padding(horizontal = 16.dp),
						enabled = enabled
					)
				}
			}
		}
	}
}

@Composable
private fun SliderWithTicks(
	ticks: List<Float>,
	horizontalPadding: Dp,
	trackInset: Dp,
	slider: @Composable () -> Unit
) {
	Box(modifier = Modifier.fillMaxWidth()) {
		slider()
		if (ticks.isNotEmpty()) {
			ChapterTicks(
				ticks = ticks,
				trackInset = trackInset,
				modifier = Modifier
					.matchParentSize()
					.padding(horizontal = horizontalPadding)
			)
		}
	}
}

@Composable
private fun ChapterTicks(
	ticks: List<Float>,
	trackInset: Dp,
	modifier: Modifier = Modifier
) {
	val density = LocalDensity.current
	val color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
	val strokeWidth = with(density) { 2.dp.toPx() }
	val halfHeight = with(density) { 4.dp.toPx() }
	val inset = with(density) { trackInset.toPx() }

	Canvas(modifier = modifier) {
		val usableWidth = (size.width - inset * 2).coerceAtLeast(0f)
		if (usableWidth <= 0f) return@Canvas

		ticks.forEach { fraction ->
			val x = inset + usableWidth * fraction.coerceIn(0f, 1f)
			drawLine(
				color = color,
				start = Offset(x, size.height / 2f - halfHeight),
				end = Offset(x, size.height / 2f + halfHeight),
				strokeWidth = strokeWidth,
				cap = StrokeCap.Round
			)
		}
	}
}
