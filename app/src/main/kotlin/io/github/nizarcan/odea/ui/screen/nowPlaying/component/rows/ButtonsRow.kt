/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.nowPlaying.component.rows

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.filled.RepeatOn
import io.github.nizarcan.odea.icons.filled.RepeatOneOn
import io.github.nizarcan.odea.icons.filled.ShuffleOn
import io.github.nizarcan.odea.icons.filled.SkipNext
import io.github.nizarcan.odea.icons.filled.SkipPrevious
import io.github.nizarcan.odea.icons.outlined.Repeat
import io.github.nizarcan.odea.icons.outlined.Shuffle
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.ui.util.playPauseIconPainter

@Composable
fun NowPlayingButtonsRow() {
	val player = koinInject<PlayerRepository>()
	val preferenceManager = koinInject<PreferenceManager>()
	val playerState by player.uiState.collectAsStateWithLifecycle()
	val audiobookState by player.audiobookState.collectAsStateWithLifecycle()
	val isBook = audiobookState.isBook
	val hasChapters = audiobookState.hasChapters
	val interactionSource = remember { MutableInteractionSource() }
	val isPressed by interactionSource.collectIsPressedAsState()
	val scale = remember { Animatable(1f) }
	val enabled = playerState.currentSong != null
	val haptic = LocalHapticFeedback.current

	val hapticType = if (playerState.isPaused) {
		HapticFeedbackType.ToggleOn
	} else {
		HapticFeedbackType.ToggleOff
	}

	val repeatStateDescription = stringResource(when (playerState.repeatMode) {
		1 -> R.string.info_repeat_one
		2 -> R.string.info_repeat_all
		else -> R.string.info_repeat_off
	})

	LaunchedEffect(isPressed) {
		if (!isPressed) {
			if (scale.value != 1f) {
				scale.animateTo(
					targetValue = 1.2f,
					animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing)
				)
				scale.animateTo(
					targetValue = 1f,
					animationSpec = spring(
						dampingRatio = Spring.DampingRatioMediumBouncy,
						stiffness = Spring.StiffnessLow
					)
				)
			}
		} else {
			scale.animateTo(0.95f)
		}
	}

	val playPause: @Composable (Modifier) -> Unit = { modifier ->
		PlayPauseButton(
			modifier = modifier,
			scaleValue = scale.value,
			enabled = enabled,
			isPaused = playerState.isPaused,
			isLoading = playerState.isLoading,
			interactionSource = interactionSource,
			onClick = {
				haptic.performHapticFeedback(hapticType)
				player.togglePlay()
			}
		)
	}

	Row(
		modifier = Modifier.widthIn(max = 400.dp),
		horizontalArrangement = Arrangement.spacedBy(16.dp),
		verticalAlignment = Alignment.CenterVertically
	) {
		if (isBook) {
			// Books navigate chapters, not a queue: previous/next chapter around the skip buttons.
			// A book without chapters has nowhere to go, so they stay disabled and the layout keeps
			// the same shape as a chaptered book.
			val canChangeChapter = hasChapters
			SkipTrackButton(
				modifier = Modifier.weight(1f),
				previous = true,
				useChapterLabels = true,
				enabled = enabled && canChangeChapter,
				onClick = { player.previous() }
			)
			SkipButton(
				modifier = Modifier.weight(1f),
				label = "-${preferenceManager.skipBackSeconds}s",
				contentDescription = stringResource(
					R.string.action_skip_back,
					preferenceManager.skipBackSeconds
				),
				enabled = enabled,
				onClick = { player.skipBackward() }
			)
			playPause(Modifier.weight(1.3f).aspectRatio(1f))
			SkipButton(
				modifier = Modifier.weight(1f),
				label = "+${preferenceManager.skipForwardSeconds}s",
				contentDescription = stringResource(
					R.string.action_skip_forward,
					preferenceManager.skipForwardSeconds
				),
				enabled = enabled,
				onClick = { player.skipForward() }
			)
			SkipTrackButton(
				modifier = Modifier.weight(1f),
				previous = false,
				useChapterLabels = true,
				enabled = enabled && canChangeChapter,
				onClick = { player.next() }
			)
			return@Row
		}

		IconButton(
			modifier = Modifier
				.weight(1f)
				.aspectRatio(1f)
				.semantics {
					toggleableState = ToggleableState(playerState.isShuffleEnabled)
				},
			onClick = {
				player.toggleShuffle()
			},
			enabled = enabled,
		) {
			AnimatedContent(
				targetState = playerState.isShuffleEnabled,
				transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) }
			) { isShuffle ->
				Icon(
					imageVector = if (isShuffle)
						Icons.Filled.ShuffleOn
					else Icons.Outlined.Shuffle,
					contentDescription = stringResource(R.string.action_shuffle),
					modifier = Modifier.size(24.dp)
				)
			}
		}

		SkipTrackButton(
			modifier = Modifier.weight(1f),
			previous = true,
			useChapterLabels = hasChapters,
			enabled = enabled,
			onClick = { player.previous() }
		)
		playPause(Modifier.weight(1.3f).aspectRatio(1f))
		SkipTrackButton(
			modifier = Modifier.weight(1f),
			previous = false,
			useChapterLabels = hasChapters,
			enabled = enabled,
			onClick = { player.next() }
		)

		IconButton(
			modifier = Modifier
				.weight(1f)
				.aspectRatio(1f)
				.semantics {
					stateDescription = repeatStateDescription
				},
			onClick = {
				player.toggleRepeat()
			},
			enabled = enabled,
		) {
			AnimatedContent(
				targetState = playerState.repeatMode,
				transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) }
			) { mode ->
				Icon(
					imageVector = when (mode) {
						1 -> Icons.Filled.RepeatOneOn
						2 -> Icons.Filled.RepeatOn
						else -> Icons.Outlined.Repeat
					},
					contentDescription = null,
					modifier = Modifier.size(24.dp)
				)
			}
		}
	}
}

@Composable
private fun PlayPauseButton(
	modifier: Modifier,
	scaleValue: Float,
	enabled: Boolean,
	isPaused: Boolean,
	isLoading: Boolean,
	interactionSource: MutableInteractionSource,
	onClick: () -> Unit
) {
	IconButton(
		modifier = modifier
			.scale(scaleValue)
			.clip(CircleShape)
			.indication(interactionSource, ripple(color = Color.Black)),
		colors = IconButtonDefaults.filledIconButtonColors(),
		onClick = onClick,
		enabled = enabled,
		interactionSource = interactionSource
	) {
		val painter = playPauseIconPainter(isPaused)
		val description = stringResource(
			if (isPaused)
				R.string.action_play
			else R.string.action_pause
		)
		AnimatedContent(isLoading) { isBuffering ->
			if (!isBuffering) {
				Icon(
					painter = painter,
					contentDescription = description,
					modifier = Modifier.size(40.dp)
				)
			} else {
				CircularProgressIndicator(
					Modifier.size(40.dp),
					color = MaterialTheme.colorScheme.onPrimary,
					trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = .5f),
				)
			}
		}
	}
}

@Composable
private fun SkipTrackButton(
	modifier: Modifier = Modifier,
	previous: Boolean,
	useChapterLabels: Boolean,
	enabled: Boolean,
	onClick: () -> Unit
) {
	IconButton(
		modifier = modifier.aspectRatio(1f),
		onClick = onClick,
		enabled = enabled
	) {
		Icon(
			imageVector = if (previous) Icons.Filled.SkipPrevious else Icons.Filled.SkipNext,
			contentDescription = stringResource(
				when {
					useChapterLabels && previous -> R.string.action_previous_chapter
					useChapterLabels -> R.string.action_next_chapter
					previous -> R.string.action_previous_song
					else -> R.string.action_next_song
				}
			),
			modifier = Modifier.size(32.dp)
		)
	}
}

@Composable
private fun SkipButton(
	modifier: Modifier = Modifier,
	label: String,
	contentDescription: String,
	enabled: Boolean,
	onClick: () -> Unit
) {
	IconButton(
		modifier = modifier.aspectRatio(1f),
		onClick = onClick,
		enabled = enabled
	) {
		Text(
			text = label,
			style = MaterialTheme.typography.labelLarge,
			modifier = Modifier.semantics { stateDescription = contentDescription }
		)
	}
}
