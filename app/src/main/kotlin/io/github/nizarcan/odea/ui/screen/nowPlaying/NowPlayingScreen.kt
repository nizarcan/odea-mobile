/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.nowPlaying

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.di.LocalSheetState
import io.github.nizarcan.odea.domain.model.settings.NowPlayingBackgroundStyle
import io.github.nizarcan.odea.domain.model.settings.ToolbarPosition
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.outlined.KeyboardArrowDown
import io.github.nizarcan.odea.icons.outlined.List
import io.github.nizarcan.odea.icons.outlined.Lyrics
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.ui.component.common.BlendBackground
import io.github.nizarcan.odea.ui.component.layout.SheetScaffold
import io.github.nizarcan.odea.ui.component.layout.TopBarButton
import io.github.nizarcan.odea.ui.component.toolbar.SheetActionButton
import io.github.nizarcan.odea.ui.component.toolbar.SheetToolbar
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.nowPlaying.component.controls.NowPlayingArtworkPager
import io.github.nizarcan.odea.ui.screen.nowPlaying.component.rows.NowPlayingControlsRow
import io.github.nizarcan.odea.ui.screen.nowPlaying.viewmodel.NowPlayingViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen() {
	val preferenceManager = koinInject<PreferenceManager>()
	val player = koinInject<PlayerRepository>()
	val backStack = LocalNavStack.current

	val currentScreen = backStack.lastOrNull()
	val isPlayerCurrent = currentScreen is Screen.NowPlaying
		|| currentScreen is Screen.Queue
		|| currentScreen is Screen.PlaybackSpeed
		|| currentScreen is Screen.SongDetailSheet

	val playerState by player.uiState.collectAsStateWithLifecycle()
	val audiobookState by player.audiobookState.collectAsStateWithLifecycle()
	val song = playerState.currentSong

	val viewModel = koinViewModel<NowPlayingViewModel> { parametersOf(player) }
	val songIsStarred by viewModel.songIsStarred.collectAsStateWithLifecycle()
	val songRating by viewModel.songRating.collectAsStateWithLifecycle()

	val sheetState = LocalSheetState.current
	val closeScope = rememberCoroutineScope()
	val animateToDismiss = dropUnlessResumed {
		closeScope.launch {
			sheetState.hide()
		}.invokeOnCompletion {
			if (!sheetState.isVisible) {
				backStack.remove(Screen.NowPlaying)
			}
		}
	}

	SheetScaffold(
		toolbar = { windowInsets ->
			SheetToolbar(
				modifier = Modifier.alpha(if (isPlayerCurrent) 1f else 0f),
				windowInsets = windowInsets,
				title = {
					Text(stringResource(R.string.title_now_playing))
				},
				navigationIcon = {
					TopBarButton(
						onClick = animateToDismiss,
						content = {
							Icon(
								imageVector = Icons.Outlined.KeyboardArrowDown,
								contentDescription = stringResource(R.string.action_navigate_back)
							)
						},
						shadowElevation = 4.dp
					)
				},
				actions = {
					if (!audiobookState.isBook) {
						SheetActionButton(
							icon = Icons.Outlined.Lyrics,
							contentDescription = stringResource(R.string.action_lyrics),
							onClick = dropUnlessResumed { backStack.add(Screen.Lyrics) },
							isStartRounded = true
						)
						SheetActionButton(
							icon = Icons.Outlined.List,
							contentDescription = stringResource(R.string.action_queue),
							onClick = dropUnlessResumed { backStack.add(Screen.Queue) },
							isEndRounded = true
						)
					}
				}
			)
		}
	) { contentPadding ->
		Box(Modifier.fillMaxSize()) {
			if (preferenceManager.nowPlayingBackgroundStyle
				== NowPlayingBackgroundStyle.Dynamic
			) {
				BlendBackground(
					coverArtId = song?.coverArtId,
					isPaused = playerState.isPaused || currentScreen !is Screen.NowPlaying
				)
			}
			if (!isPlayerCurrent) return@Box
			val toolbarPosition = preferenceManager.nowPlayingToolbarPosition
			val toolbarIsBottom = toolbarPosition == ToolbarPosition.Bottom
			Box(
				modifier = Modifier
					.fillMaxWidth()
					.height(200.dp)
					.background(
						brush = Brush.verticalGradient(
							0f to Color.Black.copy(alpha = if (toolbarIsBottom) 0.0f else 0.5f),
							1f to Color.Black.copy(alpha = if (toolbarIsBottom) 0.5f else 0.0f),
						)
					)
					.align(if (toolbarIsBottom) Alignment.BottomCenter else Alignment.TopCenter)
			)
			BoxWithConstraints(
				modifier = Modifier
					.padding(horizontal = 8.dp)
					.fillMaxSize()
			) {
				val isLandscape = maxWidth > maxHeight
				val padding = when {
					isLandscape -> contentPadding
					toolbarPosition == ToolbarPosition.Top -> contentPadding.plus(
						PaddingValues(
							bottom = 40.dp
						)
					)

					toolbarPosition == ToolbarPosition.Bottom -> contentPadding.plus(
						PaddingValues(
							top = 40.dp
						)
					)

					else -> contentPadding
				}
				// TODO: figure out why artwork pager unnecessarily resizes when you drag the sheet
				if (isLandscape) {
					Row(
						modifier = Modifier
							.fillMaxSize()
							.padding(padding),
						horizontalArrangement = Arrangement.SpaceEvenly,
						verticalAlignment = Alignment.CenterVertically
					) {
						NowPlayingArtworkPager(
							modifier = Modifier
								.weight(1f)
								.fillMaxHeight(),
							isLandscape = true
						)
						NowPlayingControlsRow(
							modifier = Modifier
								.weight(1f)
								.fillMaxHeight(),
							isLandscape = true,
							songIsStarred = songIsStarred,
							onSetSongIsStarred = { viewModel.starSong(it) },
							songRating = songRating,
							onSetSongRating = { viewModel.rateSong(it) }
						)
					}
				} else {
					Column(
						modifier = Modifier
							.fillMaxSize()
							.padding(padding),
						horizontalAlignment = Alignment.CenterHorizontally,
						verticalArrangement = Arrangement.Center
					) {
						NowPlayingArtworkPager(
							modifier = Modifier
								.weight(1f)
								.fillMaxWidth(),
							isLandscape = false
						)
						NowPlayingControlsRow(
							modifier = Modifier.weight(1f),
							isLandscape = false,
							songIsStarred = songIsStarred,
							onSetSongIsStarred = { viewModel.starSong(it) },
							songRating = songRating,
							onSetSongRating = { viewModel.rateSong(it) }
						)
					}
				}
			}
		}
	}
}
