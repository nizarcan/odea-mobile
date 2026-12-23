/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.component.layout

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.model.settings.NavbarConfig
import io.github.nizarcan.odea.domain.model.settings.NavbarTab
import io.github.nizarcan.odea.ui.navigation.NavigationTab
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.settings.viewmodel.NavtabsViewModel
import io.github.nizarcan.odea.ui.viewmodel.RootViewModel

@Composable
fun BottomBar(
	modifier: Modifier = Modifier,
	containerColor: Color = NavigationBarDefaults.containerColor,
	windowInsets: WindowInsets,
	enabled: Boolean = true
) {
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

	NavigationBar(
		modifier = modifier,
		containerColor = containerColor,
		windowInsets = windowInsets
	) {
		tabs.forEach { tab ->
			val selected = backStack.lastOrNull() == tab.destination
			NavigationBarItem(
				selected = selected,
				enabled = enabled,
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
				label = { Text(stringResource(tab.label)) }
			)
		}
	}
}
