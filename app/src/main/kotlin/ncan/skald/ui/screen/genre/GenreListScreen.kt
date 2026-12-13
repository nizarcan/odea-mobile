/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.ui.screen.genre

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import ncan.skald.R
import ncan.skald.R.string.info_no_genres
import ncan.skald.di.LocalBottomBarScrollManager
import ncan.skald.di.LocalSizeClass
import ncan.skald.preferences.PreferenceManager
import ncan.skald.domain.model.settings.BottomBarVisibilityMode
import ncan.skald.ui.component.common.ContentUnavailable
import ncan.skald.ui.component.layout.ArtGrid
import ncan.skald.ui.component.layout.NestedTopBar
import ncan.skald.ui.component.layout.PullToRefreshBox
import ncan.skald.ui.component.layout.RootBottomBar
import ncan.skald.ui.component.layout.RootTopBar
import ncan.skald.ui.component.snackbar.ErrorSnackBar
import ncan.skald.ui.core.UiState
import ncan.skald.domain.accounts.AccountSession
import ncan.skald.ui.screen.genre.component.GenreListScreenCard
import ncan.skald.ui.screen.genre.component.GenreListScreenCardPlaceholder
import ncan.skald.ui.screen.genre.viewmodel.GenreListViewModel
import ncan.skald.ui.util.withoutTop
import ncan.skald.ui.viewmodel.RootViewModel

@Composable
fun GenreListScreen(
	nested: Boolean
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val viewModel = koinViewModel<GenreListViewModel>(
		viewModelStoreOwner = if (nested) {
			LocalViewModelStoreOwner.current!!
		} else {
			koinInject<AccountSession>()
		}
	)
	val genresState by viewModel.uiState.collectAsStateWithLifecycle()
	val genresLazyItems = genresState.data?.collectAsLazyPagingItems()
	val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

	val rootViewModel = koinViewModel<RootViewModel>()
	LaunchedEffect(Unit) {
		rootViewModel.events.collect { event ->
			if (event is RootViewModel.Event.ScrollToTop) {
				viewModel.gridState.animateScrollToItem(0)
			}
		}
	}

	Scaffold(
		topBar = {
			if (!nested) {
				RootTopBar(
					{ Text(stringResource(R.string.title_genres)) },
					scrollBehavior
				)
			} else {
				NestedTopBar({ Text(stringResource(R.string.title_genres)) })
			}
		},
		bottomBar = {
			val sizeClass = LocalSizeClass.current
			val scrollManager = LocalBottomBarScrollManager.current
			val preferVisible =
				preferenceManager.bottomBarVisibilityMode == BottomBarVisibilityMode.AllScreens
			if (!nested
				|| (sizeClass.widthSizeClass < WindowWidthSizeClass.Medium && preferVisible)
			) {
				RootBottomBar(scrolled = scrollManager.isTriggered)
			}
		}
	) { innerPadding ->
		val isLoading = genresState is UiState.Loading || genresLazyItems?.loadState?.refresh is LoadState.Loading
		val itemCount = genresLazyItems?.itemCount ?: 0

		PullToRefreshBox(
			modifier = Modifier
				.padding(top = innerPadding.calculateTopPadding())
				.background(MaterialTheme.colorScheme.surface),
			finished = !isLoading,
			onRefresh = { viewModel.refreshGenres(true) },
			key = genresState
		) {
			ArtGrid(
				modifier = if (!nested)
					Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
				else Modifier,
				contentPadding = innerPadding.withoutTop(),
				state = viewModel.gridState,
				verticalArrangement = if (itemCount == 0 && !isLoading)
					Arrangement.Center
				else Arrangement.spacedBy(12.dp),
				columns = GridCells.Fixed(2)
			) {
				if (itemCount > 0 && genresLazyItems != null) {
					items(
						count = itemCount,
						key = { index -> genresLazyItems.peek(index)?.name ?: index },
						contentType = { "genre" }
					) { index ->
						GenreListScreenCard(
							genre = genresLazyItems[index] ?: return@items
						)
					}
				} else if (isLoading) {
					items(10) {
						GenreListScreenCardPlaceholder()
					}
				} else {
					item(span = { GridItemSpan(maxLineSpan) }) {
						ContentUnavailable(
							label = stringResource(info_no_genres)
						)
					}
				}
			}
		}
	}

	ErrorSnackBar(
		error = (genresState as? UiState.Error)?.error,
		onClearError = { viewModel.clearError() }
	)
}
