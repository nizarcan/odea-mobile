/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.lyrics.component

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import org.koin.compose.koinInject
import io.github.nizarcan.odea.preferences.PreferenceManager

@Composable
fun LyricsScreenKaraokeText(
	text: String,
	progress: Float,
	isActive: Boolean,
	isSynced: Boolean,
	isBeatByBeat: Boolean,
	onClick: () -> Unit,
	modifier: Modifier = Modifier
) {
	val preferenceManager = koinInject<PreferenceManager>()

	var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

	val smoothProgress by animateFloatAsState(
		targetValue = progress,
		animationSpec = spring(stiffness = Spring.StiffnessLow, visibilityThreshold = 0.001f)
	)

	val lyricsBeatByBeat = preferenceManager.lyricsBeatByBeat
	val lyricsBrightInactive = preferenceManager.lyricsBrightInactive

	val isRtl = textLayoutResult?.let { layout ->
		(0 until layout.lineCount).any { lineIndex ->
			layout.getBidiRunDirection(layout.getLineStart(lineIndex)) == ResolvedTextDirection.Rtl
		}
	} ?: false

	val inactiveAlpha = when {
		!isSynced -> 1f
		lyricsBrightInactive -> 0.9f
		else -> 0.35f
	}

	val alphaState = animateFloatAsState(
		targetValue = if (isActive) 1f else inactiveAlpha,
		animationSpec = spring(stiffness = Spring.StiffnessLow)
	)

	val baseTypography = MaterialTheme.typography.headlineLargeEmphasized
	val textStyle = remember(baseTypography) {
		baseTypography.copy(
			lineBreak = LineBreak(
				strategy = LineBreak.Strategy.HighQuality,
				strictness = LineBreak.Strictness.Strict,
				wordBreak = LineBreak.WordBreak.Phrase
			)
		)
	}
	val baseColor = if (lyricsBrightInactive) Color.White else MaterialTheme.colorScheme.onSurface

	Box(modifier = modifier.clickable { onClick() }) {
		Text(
			text = text,
			fontSize = 32.sp,
			fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
			textAlign = if (isRtl) TextAlign.End else TextAlign.Start,
			style = textStyle,
			color = baseColor,
			onTextLayout = { textLayoutResult = it },
			modifier = Modifier
				.fillMaxWidth()
				.graphicsLayer { alpha = alphaState.value * 0.4f }
		)

		if (isActive) {
			Text(
				text = text,
				fontSize = 32.sp,
				fontWeight = FontWeight.Bold,
				textAlign = if (isRtl) TextAlign.End else TextAlign.Start,
				style = textStyle,
				color = Color.White,
				modifier = Modifier
					.fillMaxWidth()
					.graphicsLayer {
						alpha = alphaState.value
						if (lyricsBeatByBeat && isBeatByBeat) {
							compositingStrategy = CompositingStrategy.Offscreen
						}
					}
					.then(
						if (lyricsBeatByBeat && isBeatByBeat) {
							Modifier
								.drawWithCache {
									onDrawWithContent {
										val layout = textLayoutResult ?: return@onDrawWithContent
										drawContent()

										var totalWidth = 0f
										for (i in 0 until layout.lineCount) {
											totalWidth += layout.getLineRight(i) - layout.getLineLeft(i)
										}

										val feather = 50f
										val adjustedTotalWidth = totalWidth + (feather * 2)
										val currentPixelTarget =
											(adjustedTotalWidth * smoothProgress) - feather

										var accumulatedWidth = 0f

										for (i in 0 until layout.lineCount) {
											val lineLeft = layout.getLineLeft(i)
											val lineRight = layout.getLineRight(i)
											val lineWidth = lineRight - lineLeft
											if (lineWidth <= 0f) continue

											val lineTop = layout.getLineTop(i)
											val lineBottom = layout.getLineBottom(i)

											val startOffFadeIn =
												currentPixelTarget - accumulatedWidth - feather
											val endOfFadeIn =
												currentPixelTarget - accumulatedWidth + feather

											when {
												startOffFadeIn >= lineWidth -> {
													drawRect(
														color = Color.White,
														topLeft = Offset(lineLeft, lineTop),
														size = Size(lineWidth, lineBottom - lineTop),
														blendMode = BlendMode.SrcIn
													)
												}

												endOfFadeIn <= 0f -> {
													drawRect(
														color = Color.Transparent,
														topLeft = Offset(lineLeft, lineTop),
														size = Size(lineWidth, lineBottom - lineTop),
														blendMode = BlendMode.SrcIn
													)
												}

												else -> {
													val lineIsRtl =
														layout.getBidiRunDirection(layout.getLineStart(i)) == ResolvedTextDirection.Rtl
													val startX = if (lineIsRtl) lineRight else lineLeft
													val endX = if (lineIsRtl) lineLeft else lineRight

													val brush = Brush.linearGradient(
														0.0f to Color.White,
														(startOffFadeIn / lineWidth).coerceIn(
															0f,
															1f
														) to Color.White,
														(endOfFadeIn / lineWidth).coerceIn(
															0f,
															1f
														) to Color.Transparent,
														1.0f to Color.Transparent,
														start = Offset(startX, 0f),
														end = Offset(endX, 0f)
													)

													drawRect(
														brush = brush,
														topLeft = Offset(lineLeft, lineTop),
														size = Size(lineWidth, lineBottom - lineTop),
														blendMode = BlendMode.SrcIn
													)
												}
											}
											accumulatedWidth += lineWidth
										}
									}
								}
						} else Modifier
					)
			)
		}
	}
}
