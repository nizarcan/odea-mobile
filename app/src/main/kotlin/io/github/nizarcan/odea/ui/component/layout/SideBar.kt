/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.component.layout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailState
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.model.settings.NavbarConfig
import io.github.nizarcan.odea.domain.playback.AudiobookPlaybackState
import kotlin.time.Duration.Companion.seconds
import io.github.nizarcan.odea.domain.model.settings.NavbarTab
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.ui.component.common.CoverArt
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.filled.Note
import io.github.nizarcan.odea.icons.outlined.Menu
import io.github.nizarcan.odea.icons.outlined.MenuOpen
import io.github.nizarcan.odea.ui.navigation.NavigationTab
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.settings.viewmodel.NavtabsViewModel
import io.github.nizarcan.odea.ui.util.appendArtists
import io.github.nizarcan.odea.ui.viewmodel.RootViewModel
import io.github.nizarcan.odea.util.toHoursMinutesSeconds

@Composable
fun SideBar() {
	val viewModel = koinViewModel<NavtabsViewModel>()
	val rootViewModel = koinViewModel<RootViewModel>()
	val sessionManager = koinInject<SessionManager>()
	val backStack = LocalNavStack.current
	val state by viewModel.state.collectAsStateWithLifecycle()
	val isAudiobookServer = sessionManager.audiobooks != null
	val navbarTabs = (state.data ?: NavbarConfig.default).tabs
	val tabs: List<ShellTab> = remember(isAudiobookServer, navbarTabs) {
		if (isAudiobookServer) {
			audiobookTabs
		} else {
			navbarTabs
				.filter { tab -> tab.visible }
				.map { tab ->
					val navTab = when (tab.id) {
						NavbarTab.Id.LIBRARY -> NavigationTab.LIBRARY
						NavbarTab.Id.ALBUMS -> NavigationTab.ALBUMS
						NavbarTab.Id.PLAYLISTS -> NavigationTab.PLAYLISTS
						NavbarTab.Id.ARTISTS -> NavigationTab.ARTISTS
						NavbarTab.Id.SEARCH -> NavigationTab.SEARCH
						NavbarTab.Id.GENRES -> NavigationTab.GENRES
						NavbarTab.Id.SONGS -> NavigationTab.SONGS
						NavbarTab.Id.RADIOS -> NavigationTab.RADIOS
						NavbarTab.Id.STATISTICS -> NavigationTab.STATISTICS
					}
					ShellTab(navTab.destination, navTab.iconFilled, navTab.iconOutlined, navTab.label)
				}
		}
	}

	val onTabSelected = { destination: Screen ->
		if (backStack.lastOrNull() == destination) {
			rootViewModel.requestScrollToTop()
		} else {
			backStack.apply {
				clear()
				add(destination)
			}
		}
	}

	val railState = rememberWideNavigationRailState()

	WideNavigationRail(
		state = railState,
		header = {
			Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
				SideBarHeader(state = railState)
				SideBarMiniPlayer(railExpanded = railState.targetValue == WideNavigationRailValue.Expanded)
			}
		}
	) {
		tabs.forEach { tab ->
			val selected = backStack.lastOrNull() == tab.destination
			WideNavigationRailItem(
				selected = selected,
				onClick = dropUnlessResumed {
					onTabSelected(tab.destination)
				},
				icon = {
					if (selected) {
						Icon(tab.iconFilled, null)
					} else {
						Icon(tab.iconOutlined, null)
					}
				},
				label = { Text(stringResource(tab.label)) },
				railExpanded = railState.targetValue == WideNavigationRailValue.Expanded
			)
		}
	}
}

@Composable
private fun SideBarMiniPlayer(
	railExpanded: Boolean
) {
	val backStack = LocalNavStack.current

	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()
	val audiobookState by player.audiobookState.collectAsStateWithLifecycle()
	val song = playerState.currentSong
	val isBook = audiobookState.isBook
	val bookTitle = song?.albumTitle ?: song?.title.orEmpty()
	val title = if (isBook) {
		audiobookState.currentChapter?.title ?: bookTitle
	} else {
		song?.title
	}

	val padding by animateDpAsState(
		if (railExpanded) 8.dp else 0.dp,
		animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
	)
	val containerRadius by animateDpAsState(
		if (railExpanded) 18.dp else 12.dp,
		animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
	)

	Surface(
		modifier = Modifier.padding(start = 24.dp),
		color = MaterialTheme.colorScheme.surfaceContainerHigh,
		shape = RoundedCornerShape(containerRadius),
		onClick = dropUnlessResumed {
			backStack.add(Screen.NowPlaying)
		}
	) {
		Row(
			modifier = Modifier.padding(padding.coerceAtLeast(0.dp)),
			verticalAlignment = Alignment.CenterVertically
		) {
			Box(contentAlignment = Alignment.Center) {
				CoverArt(
					modifier = Modifier.size(48.dp),
					coverArtId = song?.coverArtId,
					contentDescription = song?.title,
					shape = RoundedCornerShape(12.dp)
				)
				if (song?.coverArtId == null) {
					Icon(
						imageVector = Icons.Filled.Note,
						contentDescription = null,
						tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
					)
				}
			}
			AnimatedVisibility(
				visible = railExpanded,
				enter = fadeIn() + expandHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()),
				exit = fadeOut() + shrinkHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()),
			) {
				Column(Modifier.padding(start = 12.dp)) {
					Text(
						text = title ?: stringResource(R.string.info_not_playing),
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
						style = MaterialTheme.typography.bodyMedium
					)
					if (isBook) {
						SideBarBookSubtitle(
							player = player,
							audiobookState = audiobookState,
							bookTitle = bookTitle
						)
					} else {
						song?.artists?.let { artists ->
							Text(
								text = buildAnnotatedString {
									appendArtists(artists)
								},
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
								style = MaterialTheme.typography.bodyMedium
							)
						}
					}
				}
			}
		}
	}
}

@Composable
private fun SideBarBookSubtitle(
	player: PlayerRepository,
	audiobookState: AudiobookPlaybackState,
	bookTitle: String
) {
	val bookPositionSeconds by remember(player) {
		player.bookPosition.map { it.inWholeSeconds }.distinctUntilChanged()
	}.collectAsStateWithLifecycle(initialValue = player.bookPosition.value.inWholeSeconds)

	val remaining = audiobookState.remainingAt(bookPositionSeconds.seconds).toHoursMinutesSeconds()
	Text(
		text = if (audiobookState.hasChapters) {
			stringResource(R.string.audiobook_mini_chapter_subtitle, remaining, bookTitle)
		} else {
			stringResource(R.string.audiobook_mini_book_left, remaining)
		},
		maxLines = 1,
		overflow = TextOverflow.Ellipsis,
		color = MaterialTheme.colorScheme.onSurfaceVariant,
		style = MaterialTheme.typography.bodyMedium
	)
}

@Composable
private fun SideBarHeader(
	state: WideNavigationRailState
) {
	val scope = rememberCoroutineScope()

	IconButton(
		modifier = Modifier.padding(start = 24.dp),
		onClick = {
			scope.launch {
				if (state.targetValue == WideNavigationRailValue.Expanded)
					state.collapse()
				else state.expand()
			}
		},
	) {
		if (state.targetValue == WideNavigationRailValue.Expanded) {
			Icon(Icons.Outlined.MenuOpen, null)
		} else {
			Icon(Icons.Outlined.Menu, null)
		}
	}
}
