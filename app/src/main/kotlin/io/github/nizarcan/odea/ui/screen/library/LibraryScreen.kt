/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalBottomBarScrollManager
import io.github.nizarcan.odea.domain.manager.session.SyncManager
import io.github.nizarcan.odea.domain.model.DomainAlbumListType
import io.github.nizarcan.odea.domain.model.DomainArtistListType
import io.github.nizarcan.odea.domain.model.DomainSongCollection
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.ui.component.common.SyncProgressBar
import io.github.nizarcan.odea.ui.component.dialog.DeletionDialog
import io.github.nizarcan.odea.ui.component.dialog.DeletionTarget
import io.github.nizarcan.odea.ui.component.dialog.ShareSheet
import io.github.nizarcan.odea.ui.component.layout.PullToRefreshBox
import io.github.nizarcan.odea.ui.component.layout.RootBottomBar
import io.github.nizarcan.odea.ui.component.layout.RootTopBar
import io.github.nizarcan.odea.ui.component.snackbar.ErrorSnackBar
import io.github.nizarcan.odea.ui.core.UiState
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.ui.screen.album.viewmodel.AlbumListViewModel
import io.github.nizarcan.odea.ui.screen.artist.viewmodel.ArtistListViewModel
import io.github.nizarcan.odea.ui.screen.genre.viewmodel.GenreListViewModel
import io.github.nizarcan.odea.ui.screen.library.component.LibraryScreenContent
import io.github.nizarcan.odea.ui.screen.playlist.dialog.PlaylistCreateDialog
import io.github.nizarcan.odea.ui.screen.playlist.viewmodel.PlaylistListViewModel
import io.github.nizarcan.odea.ui.screen.stats.viewmodel.StatisticsViewModel
import io.github.nizarcan.odea.ui.viewmodel.RootViewModel

@Composable
fun LibraryScreen() {
	val accountSession = koinInject<AccountSession>()

	val albumsViewModel = koinViewModel<AlbumListViewModel>(
		key = "libraryAlbums",
		parameters = { parametersOf(DomainAlbumListType.Recent) },
		viewModelStoreOwner = accountSession
	)
	val albumsState by albumsViewModel.uiState.collectAsStateWithLifecycle()
	val albumsLazyItems = albumsState.data?.items?.collectAsLazyPagingItems() ?: return

	val playlistsViewModel = koinViewModel<PlaylistListViewModel>(
		viewModelStoreOwner = accountSession
	)
	val playlistsState by playlistsViewModel.uiState.collectAsStateWithLifecycle()
	val playlistsLazyItems = playlistsState.data?.items?.collectAsLazyPagingItems() ?: return

	val artistsViewModel = koinViewModel<ArtistListViewModel>(
		key = "libraryArtists",
		parameters = { parametersOf(DomainArtistListType.AlphabeticalByName) },
		viewModelStoreOwner = accountSession
	)
	val artistsState by artistsViewModel.uiState.collectAsStateWithLifecycle()
	val artistsLazyItems = artistsState.data?.items?.collectAsLazyPagingItems() ?: return

	val genresViewModel = koinViewModel<GenreListViewModel>(
		viewModelStoreOwner = accountSession
	)
	val genresState by genresViewModel.uiState.collectAsStateWithLifecycle()
	val genresLazyItems = genresState.data?.collectAsLazyPagingItems() ?: return

	val statsViewModel = koinViewModel<StatisticsViewModel>(
		viewModelStoreOwner = accountSession
	)
	val statsState by statsViewModel.state.collectAsStateWithLifecycle()

	val syncManager = koinInject<SyncManager>()
	val syncState by syncManager.syncState.collectAsStateWithLifecycle()
	val listsLoading = albumsState is UiState.Loading ||
		playlistsState is UiState.Loading ||
		artistsState is UiState.Loading ||
		genresState is UiState.Loading

	var shareId by rememberSaveable { mutableStateOf<String?>(null) }
	var playlistDeletionId by rememberSaveable { mutableStateOf<String?>(null) }
	var playlistCreateDialogShown by rememberSaveable { mutableStateOf(false) }

	val player = koinInject<PlayerRepository>()

	val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

	var wasSyncing by remember { mutableStateOf(syncState.isSyncing) }
	LaunchedEffect(syncState.isSyncing) {
		if (wasSyncing && !syncState.isSyncing) {
			albumsViewModel.refreshAlbums(false)
			playlistsViewModel.refreshPlaylists(false)
			artistsViewModel.refreshArtists(false)
			genresViewModel.refreshGenres(false)
		}
		wasSyncing = syncState.isSyncing
	}

	val gridState = rememberLazyGridState()
	val rootViewModel = koinViewModel<RootViewModel>()
	LaunchedEffect(Unit) {
		rootViewModel.events.collect { event ->
			if (event is RootViewModel.Event.ScrollToTop) {
				gridState.animateScrollToItem(0)
			}
		}
	}

	Scaffold(
		topBar = {
			RootTopBar(
				{
					Text(stringResource(R.string.title_library))
				}, scrollBehavior
			)
			SyncProgressBar(
				modifier = Modifier.systemBarsPadding(),
				visible = syncState.isSyncing || listsLoading,
				progress = if (syncState.isSyncing) {
					syncState.progress.takeIf { it > 0f }
				} else {
					null
				}
			)
		},
		bottomBar = {
			val scrollManager = LocalBottomBarScrollManager.current
			RootBottomBar(scrolled = scrollManager.isTriggered)
		}
	) { innerPadding ->
		Box(
			modifier = Modifier
				.fillMaxSize()
				.padding(top = innerPadding.calculateTopPadding())
				.background(MaterialTheme.colorScheme.surface)
		) {
			PullToRefreshBox(
				modifier = Modifier.fillMaxSize(),
				finished = !listsLoading,
				onRefresh = {
					albumsViewModel.refreshAlbums(true)
					playlistsViewModel.refreshPlaylists(true)
					artistsViewModel.refreshArtists(true)
					genresViewModel.refreshGenres(true)
				},
				key = listOf(albumsState, playlistsState, artistsState, genresState)
			) {
				val selectedAlbum = albumsState.data?.selected
				val selectedArtist = artistsState.data?.selected
				val selectedPlaylist = playlistsState.data?.selected

				LibraryScreenContent(
					state = gridState,
					scrollBehavior = scrollBehavior,
					innerPadding = innerPadding,
					onSetShareId = { shareId = it },

					albumsState = albumsLazyItems,
					selectedAlbum = albumsState.data?.selected,
					selectedAlbumIsStarred = selectedAlbum?.starredAt != null,
					selectedAlbumRating = selectedAlbum?.userRating ?: 0,
					onSelectAlbum = {
						albumsViewModel.selected = it
					},
					onClearAlbumSelection = {
						albumsViewModel.selected = null
					},
					onStarSelectedAlbum = { albumsViewModel.starAlbum(it) },
					onPlayAlbumNext = { selectedAlbum?.let { player.playNext(it as DomainSongCollection) } },
					onAddAlbumToQueue = { selectedAlbum?.let { player.appendQueue(selectedAlbum as DomainSongCollection) } },
					onRateSelectedAlbum = { albumsViewModel.setRating(it) },

					artistsState = artistsLazyItems,
					selectedArtist = selectedArtist,
					selectedArtistAlbums = null,
					selectedArtistIsStarred = artistsState.data?.selected?.starredAt != null,
					onSelectArtist = { artistsViewModel.selectArtist(it) },
					onClearArtistSelection = { artistsViewModel.clearSelection() },
					onStarSelectedArtist = { artistsViewModel.starArtist(it) },
					onPlayArtistNext = {
						if (selectedArtist != null) artistsViewModel.playArtistAlbumsNext(
							player
						)
					},
					onAddArtistToQueue = {
						if (selectedArtist != null) artistsViewModel.addArtistAlbumsToQueue(
							player
						)
					},

					playlistsState = playlistsLazyItems,
					selectedPlaylist = selectedPlaylist,
					onSelectPlaylist = {
						playlistsViewModel.selected = it
					},
					onClearPlaylistSelection = { playlistsViewModel.clear() },
					onDeletePlaylist = { playlistDeletionId = it },
					onPlayPlaylistNext = {
						if (selectedPlaylist != null) player.playNext(
							selectedPlaylist as DomainSongCollection
						)
					},
					onAddPlaylistToQueue = {
						if (selectedPlaylist != null) player.appendQueue(
							selectedPlaylist as DomainSongCollection
						)
					},

					genresState = genresLazyItems,
					statsState = statsState
				)
			}
		}
	}

	val flattenedErrors = listOf(
		(albumsState as? UiState.Error)?.error,
		(playlistsState as? UiState.Error)?.error,
		(artistsState as? UiState.Error)?.error,
		(genresState as? UiState.Error)?.error
	).filterNotNull()
		.distinctBy { it.cause ?: it }
		.takeIf { it.isNotEmpty() }
		?.joinToString("\n\n") { it.stackTraceToString() }

	ErrorSnackBar(
		error = flattenedErrors?.let { Error(it) },
		onClearError = {
			albumsViewModel.clearError()
			playlistsViewModel.clearError()
			artistsViewModel.clearError()
			genresViewModel.clearError()
		}
	)

	ShareSheet(
		id = shareId,
		onDismissRequest = { shareId = null }
	)

	DeletionDialog(
		target = playlistDeletionId?.let { DeletionTarget.Playlist(it) },
		onDismissRequest = { playlistDeletionId = null },
		onRefresh = { playlistsViewModel.refreshPlaylists(false) }
	)

	if (playlistCreateDialogShown) {
		PlaylistCreateDialog(
			onDismissRequest = { playlistCreateDialogShown = false },
			onRefresh = { playlistsViewModel.refreshPlaylists(true) }
		)
	}
}
