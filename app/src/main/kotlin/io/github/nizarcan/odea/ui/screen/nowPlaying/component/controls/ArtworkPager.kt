/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.nowPlaying.component.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import org.koin.compose.koinInject
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.model.settings.CoverArtTapAction
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.nowPlaying.component.NowPlayingArtwork

@Composable
fun NowPlayingArtworkPager(
	modifier: Modifier = Modifier,
	isLandscape: Boolean
) {
	val backStack = LocalNavStack.current
	val preferenceManager = koinInject<PreferenceManager>()
	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()
	val audiobookState by player.audiobookState.collectAsStateWithLifecycle()

	// A book is one piece of content: there is nothing to swipe to. Showing a single static cover
	// also keeps the pager from seeking to another file when the user drags the artwork.
	if (audiobookState.isBook) {
		val song = playerState.activeQueue.getOrNull(playerState.activeIndex)
		Box(
			modifier = modifier,
			contentAlignment = Alignment.Center
		) {
			if (song != null) {
				NowPlayingArtwork(
					song = song,
					isLandscape = isLandscape,
					onClick = null
				)
			}
		}
		return
	}

	val pagerState = rememberPagerState(
		initialPage = playerState.activeIndex.coerceAtLeast(0),
		pageCount = { playerState.activeQueue.size }
	)

	LaunchedEffect(playerState.activeIndex) {
		if (!pagerState.isScrollInProgress && playerState.activeIndex != -1 && playerState.activeIndex != pagerState.currentPage) {
			pagerState.animateScrollToPage(playerState.activeIndex)
		}
	}

	LaunchedEffect(pagerState) {
		snapshotFlow { pagerState.settledPage }.collect { page ->
			if (page != playerState.activeIndex && page in playerState.activeQueue.indices) {
				val wasPaused = playerState.isPaused
				player.playAt(playerState.normalIndex(page))
				if (wasPaused) {
					player.pause()
				}
			}
		}
	}

	HorizontalPager(
		modifier = modifier,
		state = pagerState,
		contentPadding = PaddingValues(horizontal = if (isLandscape) 0.dp else 8.dp),
		userScrollEnabled = preferenceManager.swipeToSkip,
		overscrollEffect = null
	) { page ->
		val song = playerState.activeQueue.getOrNull(page) ?: return@HorizontalPager
		val tapAction = preferenceManager.nowPlayingCoverArtAction
		val enabled = pagerState.settledPage == page
			&& tapAction != CoverArtTapAction.Disabled
		Box(
			modifier = Modifier.fillMaxSize(),
			contentAlignment = Alignment.Center
		) {
			NowPlayingArtwork(
				song = song,
				isLandscape = isLandscape,
				onClick = if (enabled) dropUnlessResumed {
					when (tapAction) {
						CoverArtTapAction.ShowLyrics -> backStack.add(Screen.Lyrics)
					}
				} else null
			)
		}
	}
}
