/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.ui.screen.song

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import org.koin.core.parameter.parametersOf
import ncan.skald.R
import ncan.skald.R.string.info_no_songs
import ncan.skald.di.LocalBottomBarScrollManager
import ncan.skald.di.LocalSizeClass
import ncan.skald.preferences.PreferenceManager
import ncan.skald.domain.manager.session.DownloadManager
import ncan.skald.domain.model.DomainSong
import ncan.skald.domain.model.DomainSongListType
import ncan.skald.domain.model.settings.BottomBarVisibilityMode
import ncan.skald.domain.model.settings.ListViewMode
import ncan.skald.playback.PlayerRepository
import ncan.skald.ui.component.common.ContentUnavailable
import ncan.skald.ui.component.dialog.DeleteDownloadTarget
import ncan.skald.ui.component.dialog.QueueDuplicateDialog
import ncan.skald.ui.component.dialog.ShareSheet
import ncan.skald.ui.component.dialog.rememberDownloadDeletionHandler
import ncan.skald.ui.component.layout.ArtGridPlaceholder
import ncan.skald.ui.component.layout.NestedTopBar
import ncan.skald.ui.component.layout.PullToRefreshBox
import ncan.skald.ui.component.layout.RootBottomBar
import ncan.skald.ui.component.layout.RootTopBar
import ncan.skald.ui.core.UiState
import ncan.skald.domain.accounts.AccountSession
import ncan.skald.ui.screen.song.component.SongListScreenItem
import ncan.skald.ui.screen.song.component.SongListScreenSortButton
import ncan.skald.ui.screen.song.viewmodel.SongListViewModel
import ncan.skald.ui.util.withoutTop
import ncan.skald.ui.viewmodel.RootViewModel

@Composable
fun SongListScreen(
	nested: Boolean,
	listType: DomainSongListType? = null
) {
	val viewModel = koinViewModel<SongListViewModel>(
		key = listType.toString(),
		parameters = { parametersOf(listType) },
		viewModelStoreOwner = if (nested) {
			LocalViewModelStoreOwner.current!!
		} else {
			koinInject<AccountSession>()
		}
	)
	val preferenceManager = koinInject<PreferenceManager>()
	val player = koinInject<PlayerRepository>()
	val state by viewModel.uiState.collectAsStateWithLifecycle()
	val lazyPagingItems = state.data?.items?.collectAsLazyPagingItems()
	val downloadManager = koinInject<DownloadManager>()

	val selectedSorting by viewModel.selectedSorting.collectAsStateWithLifecycle()
	val selectedReversed by viewModel.selectedReversed.collectAsStateWithLifecycle()
	val selectedFilters by viewModel.selectedFilters.collectAsStateWithLifecycle()
	val downloadsMap by downloadManager.downloadsBySongId.collectAsStateWithLifecycle()

	var shareId by remember { mutableStateOf<String?>(null) }
	var songToQueue by remember { mutableStateOf<DomainSong?>(null) }
	val downloadDeletionHandler = rememberDownloadDeletionHandler()
	val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

	val actions: @Composable RowScope.() -> Unit = {
		SongListScreenSortButton(
			nested = nested,
			selectedSorting = selectedSorting,
			onSetSorting = { viewModel.setSorting(it) },
			selectedReversed = selectedReversed,
			onSetReversed = { viewModel.setReversed(it) },
			selectedFilters = selectedFilters,
			onToggleFilter = { viewModel.toggleFilter(it) }
		)
	}

	val rootViewModel = koinViewModel<RootViewModel>()
	val listState = rememberLazyListState()
	LaunchedEffect(Unit) {
		rootViewModel.events.collect { event ->
			if (event is RootViewModel.Event.ScrollToTop) {
				listState.animateScrollToItem(0)
			}
		}
	}

	Scaffold(
		topBar = {
			if (!nested) {
				RootTopBar(
					title = { Text(stringResource(R.string.title_songs)) },
					scrollBehavior = scrollBehavior,
					actions = actions
				)
			} else {
				NestedTopBar(
					title = { Text(stringResource(R.string.title_songs)) },
					actions = actions
				)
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
		val isLoading = state is UiState.Loading || lazyPagingItems?.loadState?.refresh is LoadState.Loading
		val itemCount = lazyPagingItems?.itemCount ?: 0

		PullToRefreshBox(
			modifier = Modifier
				.padding(top = innerPadding.calculateTopPadding())
				.background(MaterialTheme.colorScheme.surface),
			finished = !isLoading,
			onRefresh = { viewModel.refreshSongs(true) },
			key = state
		) {
			LazyColumn(
				modifier = if (!nested)
					Modifier
						.fillMaxSize()
						.nestedScroll(scrollBehavior.nestedScrollConnection)
				else Modifier.fillMaxSize(),
				contentPadding = innerPadding.withoutTop(),
				verticalArrangement = if (itemCount == 0 && !isLoading)
					Arrangement.Center
				else Arrangement.spacedBy(12.dp),
				state = listState
			) {
				if (itemCount > 0 && lazyPagingItems != null) {
					items(
						count = itemCount,
						key = { index -> lazyPagingItems.peek(index)?.id ?: index },
						contentType = { "song" }
					) { index ->
						val song = lazyPagingItems[index] ?: return@items

						val download = downloadsMap[song.id]
						SongListScreenItem(
							modifier = Modifier.animateItem(),
							song = song,
							selected = song == state.data?.selected,
							starred = song.starredAt != null,
							rating = song.userRating ?: 0,
							onSelect = {
								viewModel.selected = song
							},
							onDeselect = {
								viewModel.clear()
							},
							onSetStarred = {
								viewModel.starSong(it)
							},
							onSetShareId = {
								shareId = it
							},
							onPlayNext = {
								if (player.checkDuplicate(song.id, preferenceManager)) {
									songToQueue = song
								} else {
									player.playNextSingle(song)
								}
							},
							onAddToQueue = {
								if (player.checkDuplicate(song.id, preferenceManager)) {
									songToQueue = song
								} else {
									player.addToQueueSingle(song)
								}
							},
							onClick = {
								player.playNow(song)
							},
							onSetRating = { it: Int -> viewModel.rateSelectedSong(it) },
							download = download,
							onDownload = {
								downloadManager.downloadSong(song.id)
							},
							onCancelDownload = {
								downloadManager.cancelDownload(song.id)
							},
							onDeleteDownload = {
								downloadDeletionHandler.requestDelete(DeleteDownloadTarget.Single(song.id, song.title))
							}
						)
					}
				} else if (isLoading) {
					items(10) {
						ArtGridPlaceholder(viewMode = ListViewMode.List)
					}
				} else {
					item {
						ContentUnavailable(
							label = stringResource(info_no_songs)
						)
					}
				}
			}
		}
	}

	ShareSheet(
		id = shareId,
		onDismissRequest = { shareId = null }
	)

	QueueDuplicateDialog(
		song = songToQueue,
		onDismissRequest = { songToQueue = null }
	)
}
