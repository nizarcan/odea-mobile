/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.search

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.insert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalBottomBarScrollManager
import io.github.nizarcan.odea.di.LocalSizeClass
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.manager.session.DownloadManager
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainAlbumListType
import io.github.nizarcan.odea.domain.model.DomainArtist
import io.github.nizarcan.odea.domain.model.DomainArtistListType
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.DomainSongCollection
import io.github.nizarcan.odea.domain.model.settings.BottomBarVisibilityMode
import io.github.nizarcan.odea.domain.model.settings.ListViewMode
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.ui.component.common.ContentUnavailable
import io.github.nizarcan.odea.ui.component.common.ErrorBox
import io.github.nizarcan.odea.ui.component.dialog.DeleteDownloadTarget
import io.github.nizarcan.odea.ui.component.dialog.QueueDuplicateDialog
import io.github.nizarcan.odea.ui.component.dialog.ShareSheet
import io.github.nizarcan.odea.ui.component.dialog.rememberDownloadDeletionHandler
import io.github.nizarcan.odea.ui.component.layout.ArtGrid
import io.github.nizarcan.odea.ui.component.layout.RootBottomBar
import io.github.nizarcan.odea.ui.component.layout.artGridPlaceholder
import io.github.nizarcan.odea.ui.component.layout.horizontalSection
import io.github.nizarcan.odea.ui.core.UiState
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.outlined.Close
import io.github.nizarcan.odea.icons.outlined.History
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.album.component.AlbumListScreenGridItem
import io.github.nizarcan.odea.ui.screen.album.viewmodel.AlbumListViewModel
import io.github.nizarcan.odea.ui.screen.artist.ArtistListScreenGridItem
import io.github.nizarcan.odea.ui.screen.artist.viewmodel.ArtistListViewModel
import io.github.nizarcan.odea.ui.screen.search.component.SearchScreenChips
import io.github.nizarcan.odea.ui.screen.search.component.SearchScreenTopBar
import io.github.nizarcan.odea.ui.screen.search.viewmodel.SearchViewModel
import io.github.nizarcan.odea.ui.screen.song.component.SongListScreenItem
import io.github.nizarcan.odea.ui.viewmodel.RootViewModel

enum class SearchCategory(@StringRes val res: Int) {
	ALL(R.string.title_all),
	SONGS(R.string.title_songs),
	ALBUMS(R.string.title_albums),
	ARTISTS(R.string.title_artists)
}

// TODO: clean this up, holy shit
@Composable
fun SearchScreen(
	nested: Boolean
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val downloadManager = koinInject<DownloadManager>()
	val downloadsMap by downloadManager.downloadsBySongId.collectAsStateWithLifecycle()

	val viewModel = koinViewModel<SearchViewModel>(
		viewModelStoreOwner = if (nested) {
			LocalViewModelStoreOwner.current!!
		} else {
			koinInject<AccountSession>()
		}
	)
	val selectedSong by viewModel.selectedSong.collectAsStateWithLifecycle()
	val selectedSongIsStarred by viewModel.selectedSongIsStarred.collectAsStateWithLifecycle()
	val selectedSongRating by viewModel.selectedSongRating.collectAsStateWithLifecycle()
	val selectedAlbum by viewModel.selectedAlbum.collectAsStateWithLifecycle()
	val selectedAlbumIsStarred by viewModel.selectedAlbumIsStarred.collectAsStateWithLifecycle()
	val selectedAlbumRating by viewModel.selectedAlbumRating.collectAsStateWithLifecycle()
	val selectedArtist by viewModel.selectedArtist.collectAsStateWithLifecycle()
	val selectedArtistIsStarred by viewModel.selectedArtistIsStarred.collectAsStateWithLifecycle()

	val query = viewModel.searchQuery
	val state by viewModel.searchState.collectAsStateWithLifecycle()
	val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()

	val player = koinInject<PlayerRepository>()

	var selectedCategory by remember { mutableStateOf(SearchCategory.ALL) }
	var songToQueue by remember { mutableStateOf<DomainSong?>(null) }
	var shareId by remember { mutableStateOf<String?>(null) }
	val downloadDeletionHandler = rememberDownloadDeletionHandler()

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
			Column(
				modifier = Modifier
					.background(MaterialTheme.colorScheme.surface)
					.padding(
						TopAppBarDefaults.windowInsets.asPaddingValues()
					)
			) {
				SearchScreenTopBar(
					query = query,
					nested = nested,
					onSearch = { submittedQuery ->
						viewModel.addToSearchHistory(submittedQuery)
					}
				)
				SearchScreenChips(
					selectedCategory = selectedCategory,
					onCategorySelect = { selectedCategory = it }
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
	) { contentPadding ->
		AnimatedContent(
			state,
			modifier = Modifier.fillMaxSize()
		) { uiState ->
			when (uiState) {
				is UiState.Loading -> ArtGrid(
					contentPadding = contentPadding,
					selectedViewMode = ListViewMode.List
				) {
					artGridPlaceholder(viewMode = ListViewMode.List)
				}

				is UiState.Error -> ErrorBox(uiState, padding = contentPadding)
				is UiState.Success -> {
					val results = uiState.data
					val showAll = selectedCategory == SearchCategory.ALL
					val albums = remember(results, selectedCategory) {
						if (showAll || selectedCategory == SearchCategory.ALBUMS) results.filterIsInstance<DomainAlbum>() else emptyList()
					}
					val artists = remember(results, selectedCategory) {
						if (showAll || selectedCategory == SearchCategory.ARTISTS) results.filterIsInstance<DomainArtist>() else emptyList()
					}
					val songs = remember(results, selectedCategory) {
						if (showAll || selectedCategory == SearchCategory.SONGS) results.filterIsInstance<DomainSong>() else emptyList()
					}

					if (query.text.isNotBlank() && albums.isEmpty() && artists.isEmpty() && songs.isEmpty()) {
						ContentUnavailable(
							label = stringResource(R.string.info_no_search_results)
						)
					}

					LazyVerticalGrid(
						modifier = Modifier.fillMaxSize(),
						columns = GridCells.Fixed(2),
						contentPadding = contentPadding,
						state = viewModel.gridState,
						verticalArrangement = Arrangement.spacedBy(8.dp)
					) {
						if (query.text.isNotBlank()) {
							if (songs.isNotEmpty()) {
								item(key = "songs_header", contentType = "header", span = { GridItemSpan(maxLineSpan) }) {
									Text(
										stringResource(R.string.title_songs),
										style = MaterialTheme.typography.headlineSmall,
										modifier = Modifier.padding(
											horizontal = 16.dp,
											vertical = 8.dp
										)
									)
								}
								val displaySongs = if (showAll) songs.take(10) else songs
								items(
									count = displaySongs.size,
									key = { "song_${displaySongs[it].id}" },
									contentType = { "song" },
									span = { GridItemSpan(maxLineSpan) }
								) { index ->
									val song = displaySongs[index]
									val download = downloadsMap[song.id]

									SongListScreenItem(
										modifier = Modifier.animateItem(),
										song = song,
										selected = selectedSong == song,
										starred = if (selectedSong == song) selectedSongIsStarred else song.starredAt != null,
										rating = if (selectedSong == song) selectedSongRating else (song.userRating
											?: 0),
										onSelect = { viewModel.selectSong(song) },
										onDeselect = { viewModel.clearSelectedSong() },
										onSetStarred = { viewModel.starSelectedSong(it) },
										onSetShareId = { shareId = it },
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
										onClick = { player.playNow(song) },
										onSetRating = { viewModel.rateSelectedSong(it) },
										download = download,
										onDownload = { downloadManager.downloadSong(song.id) },
										onCancelDownload = { downloadManager.cancelDownload(song.id) },
										onDeleteDownload = {
											downloadDeletionHandler.requestDelete(DeleteDownloadTarget.Single(song.id, song.title))
										}
									)
								}
							}

							horizontalSection(
								title = R.string.title_albums,
								destination = Screen.AlbumList(true),
								state = albums,
								seeAll = false
							) { album ->
								AlbumListScreenGridItem(
									modifier = Modifier
										.animateItem(fadeInSpec = null)
										.width(150.dp),
									album = album,
									selected = album == selectedAlbum,
									starred = if (album == selectedAlbum) selectedAlbumIsStarred else album.starredAt != null,
									onSelect = {
										viewModel.selectAlbum(album)
									},
									onDeselect = {
										viewModel.clearSelectedAlbum()
									},
									onSetStarred = { viewModel.starSelectedAlbum(it) },
									onSetShareId = { },
									onPlayNext = { player.playNext(album as DomainSongCollection) },
									onAddToQueue = { player.appendQueue(album as DomainSongCollection) },
									rating = if (album == selectedAlbum) selectedAlbumRating else (album.userRating ?: 0),
									onSetRating = { viewModel.rateSelectedAlbum(it) }
								)
							}

							horizontalSection(
								title = R.string.title_artists,
								destination = Screen.ArtistList(true),
								state = artists,
								seeAll = false
							) { artist ->
								ArtistListScreenGridItem(
									modifier = Modifier
										.animateItem(fadeInSpec = null)
										.width(150.dp),
									artist = artist,
									selected = artist == selectedArtist,
									selectedArtistAlbums = emptyList(),
									starred = if (artist == selectedArtist) selectedArtistIsStarred else artist.starredAt != null,
									onSelect = { viewModel.selectArtist(artist) },
									onDeselect = { viewModel.clearSelectedArtist() },
									onSetStarred = { viewModel.starSelectedArtist(it) },
									onPlayNext = { viewModel.playSelectedArtistAlbumsNext(player) },
									onAddToQueue = {
										viewModel.addSelectedArtistAlbumsToQueue(player)
									}
								)
							}
						} else {
							if (searchHistory.isNotEmpty()) {
								item(key = "history_header", contentType = "header", span = { GridItemSpan(maxLineSpan) }) {
									Text(
										text = stringResource(R.string.action_search_history),
										style = MaterialTheme.typography.titleMedium,
										color = MaterialTheme.colorScheme.primary,
										modifier = Modifier.padding(
											horizontal = 20.dp,
											vertical = 12.dp
										)
									)
								}
								items(
									count = searchHistory.size,
									key = { "history_${searchHistory[it]}" },
									contentType = { "history" },
									span = { GridItemSpan(maxLineSpan) }
								) { index ->
									val historyItem = searchHistory[index]
									ListItem(
										modifier = Modifier.clickable {
											query.clearText()
											query.edit { insert(0, historyItem) }
										},
										content = { Text(historyItem) },
										leadingContent = {
											Icon(
												imageVector = Icons.Outlined.History,
												contentDescription = null,
												tint = MaterialTheme.colorScheme.onSurfaceVariant
											)
										},
										trailingContent = {
											IconButton(onClick = {
												viewModel.removeFromSearchHistory(historyItem)
											}) {
												Icon(
													imageVector = Icons.Outlined.Close,
													contentDescription = stringResource(R.string.action_remove_from_history),
													tint = MaterialTheme.colorScheme.onSurfaceVariant
												)
											}
										}
									)
								}
							}
						}
					}
				}
			}
		}
	}

	QueueDuplicateDialog(
		song = songToQueue,
		onDismissRequest = { songToQueue = null }
	)

	ShareSheet(
		id = shareId,
		onDismissRequest = {
			shareId = null
			viewModel.clearSelectedSong()
		}
	)
}
