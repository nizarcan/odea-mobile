/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.collection

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.paging.compose.collectAsLazyPagingItems
import com.materialkolor.dynamiccolor.ColorSpec
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.R.string.title_more_by_artist
import io.github.nizarcan.odea.designsystem.theme.OdeaTheme
import io.github.nizarcan.odea.di.LocalBottomBarScrollManager
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.di.LocalSizeClass
import io.github.nizarcan.odea.domain.manager.session.DownloadManager
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.domain.model.DomainSongCollection
import io.github.nizarcan.odea.domain.model.settings.BottomBarVisibilityMode
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.outlined.Album
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.ui.component.common.ContentUnavailable
import io.github.nizarcan.odea.ui.component.dialog.ShareSheet
import io.github.nizarcan.odea.ui.component.layout.ArtCarousel
import io.github.nizarcan.odea.ui.component.layout.ArtCarouselItem
import io.github.nizarcan.odea.ui.component.layout.PullToRefreshBox
import io.github.nizarcan.odea.ui.component.layout.RootBottomBar
import io.github.nizarcan.odea.ui.component.sheet.CollectionSheet
import io.github.nizarcan.odea.ui.component.snackbar.ErrorSnackBar
import io.github.nizarcan.odea.ui.core.UiState
import io.github.nizarcan.odea.ui.navigation.Screen.ArtistDetail
import io.github.nizarcan.odea.ui.navigation.Screen.CollectionDetail
import io.github.nizarcan.odea.ui.screen.collection.component.CollectionDetailScreenFooterRow
import io.github.nizarcan.odea.ui.screen.collection.component.CollectionDetailScreenHeadingRow
import io.github.nizarcan.odea.ui.screen.collection.component.CollectionDetailScreenHeadingRowButtons
import io.github.nizarcan.odea.ui.screen.collection.component.CollectionDetailScreenSongRow
import io.github.nizarcan.odea.ui.screen.collection.component.CollectionDetailScreenSongRowDropdown
import io.github.nizarcan.odea.ui.screen.collection.component.CollectionDetailScreenTopBar
import io.github.nizarcan.odea.ui.screen.collection.viewmodel.CollectionDetailViewModel
import io.github.nizarcan.odea.ui.screen.playlist.dialog.PlaylistUpdateDialog
import io.github.nizarcan.odea.ui.util.rememberColorSchemeFromCoverArt
import io.github.nizarcan.odea.ui.util.withoutTop

@Composable
fun CollectionDetailScreen(
	collectionId: String
) {
	val preferenceManager = koinInject<PreferenceManager>()

	val viewModel = koinViewModel<CollectionDetailViewModel>(
		key = collectionId,
		parameters = { parametersOf(collectionId) }
	)

	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()

	val state by viewModel.uiState.collectAsStateWithLifecycle()
	val pagedPlaylistSongs = viewModel.pagedSongs.collectAsLazyPagingItems()
	val collection = state.data?.collection

	val selectedAlbum = state.data?.selectedAlbum
	val isReachable by viewModel.isReachable.collectAsStateWithLifecycle()

	var shareId by remember { mutableStateOf<String?>(null) }

	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val coverPicker = rememberLauncherForActivityResult(
		ActivityResultContracts.PickVisualMedia()
	) { uri ->
		if (uri == null) return@rememberLauncherForActivityResult
		scope.launch {
			val bytes = runCatching {
				withContext(Dispatchers.IO) {
					context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
				}
			}.getOrNull() ?: return@launch
			val contentType = context.contentResolver.getType(uri)
			viewModel.uploadPlaylistCover(bytes, contentType)
		}
	}

	val otherAlbums by viewModel.otherAlbums.collectAsStateWithLifecycle()
	val downloadManager = koinInject<DownloadManager>()
	val downloadsMap by downloadManager.downloadsBySongId.collectAsStateWithLifecycle()
	val backStack = LocalNavStack.current

	val titleAlphaState = remember {
		derivedStateOf {
			if (viewModel.listState.firstVisibleItemIndex >= 1) return@derivedStateOf 1f
			val height =
				viewModel.listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }?.size?.toFloat()
					?: 0f
			if (height > 0f) {
				val threshold = height * 0.4f
				((viewModel.listState.firstVisibleItemScrollOffset.toFloat() - threshold) / (height - threshold)).coerceIn(
					0f,
					1f
				)
			} else {
				0f
			}
		}
	}
	val sortedAlbum = remember(collection) {
		(collection as? DomainAlbum)?.let { album ->
			album.copy(
				songs = album.songs.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }))
			)
		}
	}
	val albumDiscGroups = remember(sortedAlbum) {
		sortedAlbum?.songs?.groupBy { it.discNumber }.orEmpty()
	}
	val albumSongIndexById = remember(sortedAlbum) {
		sortedAlbum?.songs?.withIndex()?.associate { (i, s) -> s.id to i }.orEmpty()
	}
	val sortedOtherAlbums = remember(otherAlbums) {
		otherAlbums.sortedByDescending { it.playCount }.toImmutableList()
	}
	val colorScheme = if (preferenceManager.dynamicTheming) {
		rememberColorSchemeFromCoverArt(
			coverArtId = collection?.coverArtId,
			specVersion = ColorSpec.SpecVersion.SPEC_2025
		)
	} else {
		null
	}

	OdeaTheme(colorScheme) {
		Scaffold(
			topBar = {
				CollectionDetailScreenTopBar(
					albumInfo = state.data?.albumInfo,
					collection = collection,
					titleAlpha = { titleAlphaState.value },
					onSetShareId = { shareId = it },
					onUploadCover = {
						coverPicker.launch(
							PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
						)
					},
					onRemoveCover = viewModel::removePlaylistCover,
					onPlayNext = { if (collection != null) player.playNext(collection) },
					onAddToQueue = { if (collection != null) player.appendQueue(collection) },
					rating = state.data?.rating,
					onSetRating = if (collection !is DomainPlaylist) {
						{ viewModel.rateAlbum(it) }
					} else null,
					starred = state.data?.starred,
					onSetStarred = if (collection !is DomainPlaylist) {
						{ viewModel.starAlbum(it) }
					} else null,
					refreshCollection = { viewModel.refreshCollection(false) }
				)
			},
			bottomBar = {
				val sizeClass = LocalSizeClass.current
				val scrollManager = LocalBottomBarScrollManager.current
				val preferVisible =
					preferenceManager.bottomBarVisibilityMode == BottomBarVisibilityMode.AllScreens
				if (sizeClass.widthSizeClass < WindowWidthSizeClass.Medium && preferVisible) {
					RootBottomBar(scrolled = scrollManager.isTriggered)
				}
			}
		) { contentPadding ->
			PullToRefreshBox(
				modifier = Modifier
					.padding(top = contentPadding.calculateTopPadding())
					.background(MaterialTheme.colorScheme.surface),
				finished = state !is UiState.Loading,
				onRefresh = { viewModel.refreshCollection(true) },
				key = state
			) {
				LazyColumn(
					modifier = Modifier
						.background(MaterialTheme.colorScheme.surface)
						.fillMaxSize(),
					horizontalAlignment = Alignment.CenterHorizontally,
					contentPadding = contentPadding.withoutTop(),
					state = viewModel.listState
				) {
					if (collection == null) return@LazyColumn

					item(key = "heading", contentType = "heading") {
						CollectionDetailScreenHeadingRow(
							collection = collection,
							titleAlpha = { 1f - titleAlphaState.value }
						)
					}

					item(key = "buttons", contentType = "buttons") {
						CollectionDetailScreenHeadingRowButtons(
							collection = collection
						)
					}

					if (sortedAlbum != null) {
						val multipleDiscs = albumDiscGroups.size > 1
						albumDiscGroups.forEach { group ->
							if (group.key != null && multipleDiscs) {
								item(key = "disc_${group.key}", contentType = "disc_header") {
									Row(
										modifier = Modifier
											.fillMaxWidth()
											.padding(horizontal = 16.dp)
											.padding(
												top = if (group.key == 1) 0.dp else 12.dp,
												bottom = 4.dp
											)
											.heightIn(min = 32.dp),
										verticalAlignment = Alignment.CenterVertically
									) {
										Icon(
											imageVector = Icons.Outlined.Album,
											contentDescription = null,
											tint = MaterialTheme.colorScheme.onSurfaceVariant,
											modifier = Modifier.size(20.dp)
										)

										Spacer(modifier = Modifier.width(8.dp))

										Text(
											text = stringResource(
												R.string.title_disc_number,
												group.key as Int
											),
											style = MaterialTheme.typography.titleMediumEmphasized,
											fontWeight = FontWeight(600),
											color = MaterialTheme.colorScheme.onSurfaceVariant
										)
									}
								}
							}
							itemsIndexed(
								items = group.value,
								key = { idx, song -> "${group.key}_${song.id}_$idx" },
								contentType = { _, _ -> "song" }
							) { index, song ->
								val download = downloadsMap[song.id]
								val showArtist = remember(song.artists, song.albumArtists) {
									song.artists.toSet() != song.albumArtists.toSet()
								}
								Box {
									CollectionDetailScreenSongRow(
										song = song,
										index = index,
										count = group.value.size,
										isPlaylist = false,
										onClick = {
											player.playNow(
												collection = sortedAlbum,
												startIndex = albumSongIndexById[song.id] ?: index
											)
										},
										onLongClick = {
											viewModel.selectSong(song, index)
										},
										onPlayNext = {
											player.playNextSingle(song)
										},
										onAddToQueue = {
											player.addToQueueSingle(song)
										},
										isStarred = song.starredAt != null,
										download = download,
										isOffline = !isReachable,
										showArtist = showArtist
									)
									CollectionDetailScreenSongRowDropdown(
										expanded = state.data?.selectedSong == song,
										onDismissRequest = { viewModel.clearSelection() },
											onRemoveStar = { viewModel.unstarSelectedSong() },
											onAddStar = { viewModel.starSelectedSong() },
											onShare = { shareId = song.id },
											isPlaylist = false,
											collectionId = collection.id,
											song = song,
											onRemoveFromPlaylist = { viewModel.removeFromPlaylist() },
											starred = song.starredAt != null,
											downloadStatus = download?.status,
											onDownload = { downloadManager.downloadSong(song.id) },
											onCancelDownload = { downloadManager.cancelDownload(song.id) },
											onDeleteDownload = { downloadManager.deleteDownload(song.id) },
											onPlayNext = { player.playNextSingle(song) },
											onAddToQueue = { player.addToQueueSingle(song) },
											rating = song.userRating ?: 0,
											onSetRating = { viewModel.rateSelectedSong(it) }
										)
									}
								}
							}
						} else {
						items(
							count = pagedPlaylistSongs.itemCount,
							key = { index -> "${collection.id}_$index" }
						) { index ->
							val song = pagedPlaylistSongs[index] ?: return@items
							val download = downloadsMap[song.id]
							Box {
								CollectionDetailScreenSongRow(
									song = song,
									index = index,
									count = pagedPlaylistSongs.itemCount,
									isPlaylist = true,
									onClick = {
										if (playerState.currentSong?.id != song.id) {
											player.playNow(collection, index)
										} else {
											player.togglePlay()
										}
									},
									onLongClick = {
										viewModel.selectSong(song, index)
									},
									onPlayNext = {
										player.playNextSingle(song)
									},
									onAddToQueue = {
										player.addToQueueSingle(song)
									},
									isStarred = song.starredAt != null,
									download = download,
									isOffline = !isReachable
								)
								CollectionDetailScreenSongRowDropdown(
									expanded = state.data?.selectedIndex == index && state.data?.selectedSong?.id == song.id,
									onDismissRequest = { viewModel.clearSelection() },
									onRemoveStar = { viewModel.unstarSelectedSong() },
									onAddStar = { viewModel.starSelectedSong() },
									onShare = { shareId = song.id },
									isPlaylist = true,
									collectionId = collection.id,
									song = song,
									onRemoveFromPlaylist = { viewModel.removeFromPlaylist() },
									starred = song.starredAt != null,
									downloadStatus = download?.status,
									onDownload = { downloadManager.downloadSong(song.id) },
									onCancelDownload = { downloadManager.cancelDownload(song.id) },
									onDeleteDownload = { downloadManager.deleteDownload(song.id) },
									onPlayNext = { player.playNextSingle(song) },
									onAddToQueue = { player.addToQueueSingle(song) },
									rating = song.userRating ?: 0,
									onSetRating = { viewModel.rateSelectedSong(it) }
								)
							}
						}
					}

					val isCollectionEmpty = if (collection is DomainPlaylist) {
						pagedPlaylistSongs.itemCount == 0
					} else {
						collection.songs.isEmpty()
					}

					if (isCollectionEmpty) {
						item {
							ContentUnavailable(
								label = stringResource(R.string.info_no_songs)
							)
						}
					}

					item { CollectionDetailScreenFooterRow(collection) }

					(collection as? DomainAlbum)?.artistName?.let { artistName ->
						item {
							var albumToAddToPlaylist by remember<MutableState<DomainAlbum?>> {
								mutableStateOf(
									null
								)
							}

							ArtCarousel(
								title = stringResource(
									title_more_by_artist,
									formatArgs = arrayOf(artistName)
								),
								items = sortedOtherAlbums
							) { album ->
								ArtCarouselItem(
									coverArtId = album.coverArtId,
									title = album.name ?: "[unknown album]",
									contentDescription = album.name,
									onSelect = {
										viewModel.selectAlbum(album)
									},
									onClick = dropUnlessResumed {
										backStack.add(CollectionDetail(album.id))
									}
								)
								if (selectedAlbum != null && selectedAlbum == album) {
									val isStarred = album.starredAt != null

									CollectionSheet(
										onDismissRequest = { viewModel.clearSelection() },
										collection = album,
										onShare = {
											shareId = album.id
										},
										onPlayNext = { player.playNext(selectedAlbum as DomainSongCollection) },
										onAddToQueue = { player.appendQueue(selectedAlbum as DomainSongCollection) },
										onAddAllToPlaylist = { albumToAddToPlaylist = album },
										onViewArtist = dropUnlessResumed {
											backStack.add(
												ArtistDetail(album.artistId)
											)
										},
										rating = album.userRating ?: 0,
										onSetRating = { viewModel.rateSelectedAlbum(it) },
										starred = isStarred,
										onSetStarred = {
											viewModel.starSelectedAlbum(!isStarred)
										},
										isImageAbsent = state.data?.isCoverAbsent ?: false
									)
								}
							}
							if (albumToAddToPlaylist != null) {
								albumToAddToPlaylist?.let {
									PlaylistUpdateDialog(
										songIds = it.songs.map { song -> song.id }
											.toPersistentList(),
										onDismissRequest = { albumToAddToPlaylist = null }
									)
								}
							}
						}
					}
				}
			}
		}

		ErrorSnackBar(
			error = (state as? UiState.Error)?.error,
			onClearError = { viewModel.clearError() }
		)

		ShareSheet(
			id = shareId,
			onDismissRequest = {
				shareId = null
				viewModel.clearSelection()
			}
		)
	}
}
