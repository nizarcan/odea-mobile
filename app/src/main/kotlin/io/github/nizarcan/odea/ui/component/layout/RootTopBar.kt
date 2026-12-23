/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.component.layout

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import org.koin.compose.koinInject
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import org.koin.compose.viewmodel.koinViewModel
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.model.settings.NavbarConfig
import io.github.nizarcan.odea.domain.model.settings.NavbarTab
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.outlined.AccountCircle
import io.github.nizarcan.odea.icons.outlined.LibraryBooks
import io.github.nizarcan.odea.icons.outlined.LibraryMusic
import io.github.nizarcan.odea.icons.outlined.Search
import io.github.nizarcan.odea.ui.component.common.TooltipBox
import io.github.nizarcan.odea.ui.component.sheet.AccountSheet
import io.github.nizarcan.odea.ui.core.UiState
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.settings.viewmodel.NavtabsViewModel

@Composable
fun RootTopBar(
	title: @Composable () -> Unit,
	scrollBehavior: TopAppBarScrollBehavior,
	actions: @Composable RowScope.() -> Unit = {},
) {
	val navViewModel = koinViewModel<NavtabsViewModel>()
	val navState by navViewModel.state.collectAsStateWithLifecycle()
	val navConfig = (navState as? UiState.Success)?.data

	MediumFlexibleTopAppBar(
		title = {
			CompositionLocalProvider(
				LocalTextStyle provides when (LocalTextStyle.current) {
					MaterialTheme.typography.headlineMedium -> MaterialTheme.typography.headlineSmall
					else -> MaterialTheme.typography.titleLarge
				}
			) {
				title()
			}
		},
		actions = {
			actions()
			Actions(navConfig = navConfig)
		},
		scrollBehavior = scrollBehavior,
		colors = TopAppBarDefaults.topAppBarColors(
			scrolledContainerColor = MaterialTheme.colorScheme.surface
		),
	)
}

@Composable
private fun Actions(
	navConfig: NavbarConfig?,
) {
	val backStack = LocalNavStack.current
	val sessionManager = koinInject<SessionManager>()
	val isAudiobookServer = sessionManager.audiobooks != null

	val isSearchEnabled = !isAudiobookServer && navConfig?.tabs?.any {
		it.id == NavbarTab.Id.SEARCH && it.visible
	} == true

	var accountSheetOpen by rememberSaveable { mutableStateOf(false) }

	if (!isSearchEnabled) {
		TooltipBox(stringResource(R.string.title_search)) {
			IconButton(
				onClick = dropUnlessResumed {
					if (isAudiobookServer) {
						backStack.add(Screen.AudiobookSearch(nested = true))
					} else {
						backStack.add(Screen.Search(nested = true))
					}
				}
			) {
				Icon(
					imageVector = Icons.Outlined.Search,
					contentDescription = stringResource(R.string.title_search)
				)
			}
		}
	}

	TooltipBox(stringResource(R.string.title_account)) {
		IconButton(onClick = {
			accountSheetOpen = true
		}) {
			BadgedBox(
				badge = {
					Badge(
						containerColor = MaterialTheme.colorScheme.primary,
						contentColor = MaterialTheme.colorScheme.onPrimary
					) {
						Icon(
							imageVector = if (isAudiobookServer) {
								Icons.Outlined.LibraryBooks
							} else {
								Icons.Outlined.LibraryMusic
							},
							contentDescription = null,
							modifier = Modifier.size(10.dp)
						)
					}
				}
			) {
				Icon(
					imageVector = Icons.Outlined.AccountCircle,
					contentDescription = stringResource(R.string.title_account)
				)
			}
		}
	}

	if (accountSheetOpen) {
		AccountSheet(onDismissRequest = { accountSheetOpen = false })
	}
}
