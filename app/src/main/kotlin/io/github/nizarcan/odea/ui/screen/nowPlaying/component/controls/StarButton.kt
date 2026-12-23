/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.nowPlaying.component.controls

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.filled.Star
import io.github.nizarcan.odea.icons.outlined.Star
import io.github.nizarcan.odea.playback.PlayerRepository

@Composable
fun NowPlayingStarButton(
	songIsStarred: Boolean,
	onSetSongIsStarred: (Boolean) -> Unit
) {
	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()
	IconButton(
		onClick = {
			onSetSongIsStarred(!songIsStarred)
		},
		colors = IconButtonDefaults.filledTonalIconButtonColors(),
		modifier = Modifier.size(32.dp),
		enabled = playerState.currentSong != null
	) {
		AnimatedContent(
			targetState = songIsStarred,
			transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) }
		) { isStarred ->
			Icon(
				if (isStarred) Icons.Filled.Star else Icons.Outlined.Star,
				contentDescription = stringResource(R.string.action_star)
			)
		}
	}
}
