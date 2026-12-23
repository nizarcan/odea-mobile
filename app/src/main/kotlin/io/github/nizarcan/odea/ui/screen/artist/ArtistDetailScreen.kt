/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.artist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import com.materialkolor.dynamiccolor.ColorSpec
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.database.entity.DownloadStatus
import io.github.nizarcan.odea.designsystem.theme.OdeaTheme
import io.github.nizarcan.odea.di.LocalBottomBarScrollManager
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.di.LocalSizeClass
import io.github.nizarcan.odea.domain.manager.session.DownloadManager
import io.github.nizarcan.odea.domain.manager.session.connectivity.ReachabilityFlow
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.DomainSongListType
import io.github.nizarcan.odea.domain.model.settings.ArtistAlbumViewMode
import io.github.nizarcan.odea.domain.model.settings.BottomBarVisibilityMode
import io.github.nizarcan.odea.domain.model.settings.DownloadDeletionType
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.outlined.Grid
import io.github.nizarcan.odea.icons.outlined.List
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.ui.component.common.ErrorBox
import io.github.nizarcan.odea.ui.component.common.SongRow
import io.github.nizarcan.odea.ui.component.dialog.BulkDownloadDialog
import io.github.nizarcan.odea.ui.component.dialog.BulkDownloadTarget
import io.github.nizarcan.odea.ui.component.dialog.DeleteDownloadTarget
import io.github.nizarcan.odea.ui.component.dialog.ShareSheet
import io.github.nizarcan.odea.ui.component.dialog.rememberDownloadDeletionHandler
import io.github.nizarcan.odea.ui.component.layout.ArtCarousel
import io.github.nizarcan.odea.ui.component.layout.ArtCarouselItem
import io.github.nizarcan.odea.ui.component.layout.RootBottomBar
import io.github.nizarcan.odea.ui.core.UiState
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.album.component.AlbumListScreenGridItem
import io.github.nizarcan.odea.ui.screen.album.component.AlbumListScreenListItem
import io.github.nizarcan.odea.ui.screen.artist.component.ArtistActionButtons
import io.github.nizarcan.odea.ui.screen.artist.component.ArtistDetailScreenHeading
import io.github.nizarcan.odea.ui.screen.artist.component.ArtistDetailScreenTopBar
import io.github.nizarcan.odea.ui.screen.artist.viewmodel.ArtistDetailViewModel
import io.github.nizarcan.odea.ui.screen.playlist.dialog.PlaylistUpdateDialog
import io.github.nizarcan.odea.ui.util.label
import io.github.nizarcan.odea.ui.util.rememberColorSchemeFromCoverArt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArtistDetailScreen(
	artistId: String
) {
	val preferenceManager = koinInject<PreferenceManager>()

	val viewModel = koinViewModel<ArtistDetailViewModel>(
		key = artistId,
		parameters = { parametersOf(artistId) }
	)
	val player = koinInject<PlayerRepository>()

	val selection by viewModel.selectedSong.collectAsStateWithLifecycle()
	val selectedSongRating by viewModel.selectedSongRating.collectAsStateWithLifecycle()

	val selectedAlbum by viewModel.selectedAlbum.collectAsStateWithLifecycle()
	val selectedAlbumIsStarred by viewModel.selectedAlbumIsStarred.collectAsStateWithLifecycle()
	val selectedAlbumRating by viewModel.selectedAlbumRating.collectAsStateWithLifecycle()

	val downloadManager = koinInject<DownloadManager>()
	val density = LocalDensity.current
	val backStack = LocalNavStack.current
	val layoutDirection = LocalLayoutDirection.current
	val artistState by viewModel.artistState.collectAsStateWithLifecycle()
	val starred by viewModel.starred.collectAsStateWithLifecycle()
	val isReachable by viewModel.isReachable.collectAsStateWithLifecycle()
	val artistSongIds = remember(artistState.data?.albums) {
		artistState.data?.albums.orEmpty().flatMap { album ->
			album.songs.map { it.id }
		}
	}
	val downloadStatus by remember(downloadManager, artistSongIds) {
		downloadManager.getCollectionDownloadStatus(artistSongIds)
	}.collectAsStateWithLifecycle(DownloadStatus.NOT_DOWNLOADED)

	val spatialSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
	val effectSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()

	val scrolled by remember {
		derivedStateOf {
			viewModel.listState.firstVisibleItemIndex > 0 ||
				with(density) { viewModel.listState.firstVisibleItemScrollOffset.toDp() } >= 200.dp
		}
	}

	var showDownloadDialog by remember { mutableStateOf(false) }
	val downloadDeletionHandler = rememberDownloadDeletionHandler()

	var shareId by remember { mutableStateOf<String?>(null) }

	var playlistDialogShown by rememberSaveable { mutableStateOf(false) }

	val colorScheme = if (preferenceManager.dynamicTheming) {
		rememberColorSchemeFromCoverArt(
			coverArtId = artistState.data?.artist?.coverArtId,
			specVersion = ColorSpec.SpecVersion.SPEC_2025
		)
	} else {
		null
	}

	OdeaTheme(colorScheme) {
		Scaffold(
			topBar = {
				ArtistDetailScreenTopBar(
					scrolled = scrolled,
					artistState = artistState,
					starred = starred,
					onSetStarred = { viewModel.starArtist(it) },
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
			AnimatedContent(
				targetState = artistState,
				transitionSpec = {
					(fadeIn(
						animationSpec = effectSpec
					) + scaleIn(
						initialScale = 0.8f,
						animationSpec = spatialSpec
					)) togetherWith (fadeOut(
						animationSpec = effectSpec
					) + scaleOut(
						animationSpec = spatialSpec
					))
				},
				modifier = Modifier.fillMaxSize()
			) { artistState ->
				when (artistState) {
					is UiState.Error -> Box(
						Modifier
							.fillMaxSize()
							.padding(contentPadding)
					) {
						ErrorBox(artistState)
					}

					is UiState.Loading -> Box(Modifier.fillMaxSize()) {
						ContainedLoadingIndicator(
							Modifier
								.size(80.dp)
								.align(Alignment.Center)
						)
					}

					is UiState.Success -> {
						val state = artistState.data
						BulkDownloadDialog(
							target = BulkDownloadTarget.Artist(
								name = state.artist.name,
								songIds = state.albums.flatMap { album -> album.songs.map { song -> song.id } }
							),
							showDialog = showDownloadDialog,
							onDismissRequest = { showDownloadDialog = false }
						)
						val albumList = remember(state.albums) {
							state.albums.sortedByDescending { album -> album.playCount }
								.toImmutableList()
						}
						val topSongsImmutable = remember(state.topSongs) {
							state.topSongs.toImmutableList()
						}
						val appearsOnImmutable = remember(state.appearsOnSongs) {
							state.appearsOnSongs.toImmutableList()
						}
						val similarArtistsImmutable = remember(state.similarArtists) {
							state.similarArtists.toImmutableList()
						}
						val artistAlbumViewMode = preferenceManager.artistAlbumViewMode
						val gridSize = preferenceManager.gridSize.value
						val albumRows = remember(albumList, gridSize) {
							albumList.chunked(gridSize)
						}
						val horizontalModifier = Modifier
							.fillMaxWidth()
							.padding(
								start = contentPadding.calculateStartPadding(layoutDirection),
								end = contentPadding.calculateEndPadding(layoutDirection)
							)
						val downloadsMap by downloadManager.downloadsBySongId.collectAsStateWithLifecycle()

						LazyColumn(
							modifier = Modifier.fillMaxSize(),
							state = viewModel.listState,
							contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
							verticalArrangement = Arrangement.spacedBy(12.dp),
							horizontalAlignment = Alignment.CenterHorizontally
						) {
							item(key = "heading", contentType = "heading") {
								ArtistDetailScreenHeading(
									artistName = state.artist.name,
									coverArtId = state.artist.coverArtId,
									subtitle = state.artist.biography,
									lastfm = state.artist.lastFmUrl,
									innerPadding = contentPadding,
									scrolled = scrolled
								)
							}
							item(key = "actions", contentType = "actions") {
								ArtistActionButtons(
									onPlay = { viewModel.playArtistAlbums(player) },
									onPlayShuffled = { viewModel.playArtistAlbumsShuffled(player) },
									onDownload = {
										showDownloadDialog = true
									},
									onCancelDownload = {
										downloadManager.cancelCollectionDownload(artistSongIds)
									},
									onDeleteDownload = {
										downloadDeletionHandler.requestDelete(
											target = DeleteDownloadTarget.Collection(
												state.artist.name,
												artistSongIds,
												DownloadDeletionType.ARTIST
											),
											notifySnackBar = true
										)
									},
									downloadStatus = downloadStatus,
									playEnabled = state.albums.isNotEmpty(),
									modifier = Modifier.padding(top = 8.dp)
								)
							}

							if (topSongsImmutable.isNotEmpty()) {
								item(key = "top_songs", contentType = "top_songs") {
									Column(modifier = horizontalModifier) {
										TopSongsList(
											songs = topSongsImmutable,
											selectedSong = selection,
											selectedSongRating = selectedSongRating,
											onSongSelected = {
												if (it != null) {
													viewModel.selectSong(it)
												} else {
													viewModel.clearSelection()
												}
											},
											onStarSong = viewModel::starSelectedSong,
											onRateSong = viewModel::rateSelectedSong,
											onUnstarSong = viewModel::unstarSelectedSong,
											onShareSong = { shareId = it },
											artistId = state.artist.id
										)
									}
								}
							}

							if (albumList.isNotEmpty()) {
								item(key = "albums_header", contentType = "header") {
									Row(
										modifier = horizontalModifier
											.heightIn(min = 32.dp)
											.padding(top = 8.dp)
											.padding(horizontal = 16.dp),
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.SpaceBetween
									) {
										Text(
											stringResource(R.string.title_albums),
											style = MaterialTheme.typography.titleMediumEmphasized,
											fontWeight = FontWeight(600)
										)
										SingleChoiceSegmentedButtonRow {
											ArtistAlbumViewMode.entries.forEachIndexed { index, mode ->
												SegmentedButton(
													shape = SegmentedButtonDefaults.itemShape(
														index = index,
														count = ArtistAlbumViewMode.entries.size
													),
													onClick = {
														preferenceManager.artistAlbumViewMode = mode
													},
													selected = artistAlbumViewMode == mode,
													label = {
														val icon = when (mode) {
															ArtistAlbumViewMode.Grid -> Icons.Outlined.Grid
															ArtistAlbumViewMode.List -> Icons.Outlined.List
														}
														Icon(
															imageVector = icon,
															contentDescription = mode.label()
														)
													}
												)
											}
										}
									}
								}

								when (artistAlbumViewMode) {
									ArtistAlbumViewMode.List -> {
										items(
											items = albumList,
											key = { "album_list_${it.id}" },
											contentType = { "album_list" }
										) { album ->
											Box(modifier = horizontalModifier) {
												AlbumListScreenListItem(
													modifier = Modifier.fillMaxWidth(),
													album = album,
													selected = selectedAlbum == album,
													starred = selectedAlbumIsStarred,
													rating = selectedAlbumRating,
													onSelect = { viewModel.selectAlbum(album) },
													onDeselect = { viewModel.clearAlbumSelection() },
													onSetStarred = { viewModel.starAlbum(!selectedAlbumIsStarred) },
													onSetShareId = { shareId = it },
													onPlayNext = { player.playNext(album) },
													onAddToQueue = { player.appendQueue(album) },
													onSetRating = { viewModel.rateSelectedAlbum(it) }
												)
											}
										}
									}

									ArtistAlbumViewMode.Grid -> {
										itemsIndexed(
											items = albumRows,
											key = { rowIndex, row -> "album_row_${row.firstOrNull()?.id ?: rowIndex}" },
											contentType = { _, _ -> "album_grid_row" }
										) { _, rowAlbums ->
											Row(
												modifier = horizontalModifier.padding(horizontal = 16.dp),
												horizontalArrangement = Arrangement.spacedBy(12.dp)
											) {
												rowAlbums.forEach { album ->
													Box(modifier = Modifier.weight(1f)) {
														AlbumListScreenGridItem(
															modifier = Modifier.fillMaxWidth(),
															album = album,
															selected = selectedAlbum == album,
															starred = selectedAlbumIsStarred,
															rating = selectedAlbumRating,
															onSelect = { viewModel.selectAlbum(album) },
															onDeselect = { viewModel.clearAlbumSelection() },
															onSetStarred = { viewModel.starAlbum(!selectedAlbumIsStarred) },
															onSetShareId = { shareId = it },
															onPlayNext = { player.playNext(album) },
															onAddToQueue = { player.appendQueue(album) },
															onSetRating = { viewModel.rateSelectedAlbum(it) }
														)
													}
												}
												repeat(gridSize - rowAlbums.size) {
													Spacer(modifier = Modifier.weight(1f))
												}
											}
										}
									}
								}
							}

							if (appearsOnImmutable.isNotEmpty()) {
								item(key = "appears_on_header", contentType = "header") {
									Row(
										modifier = horizontalModifier
											.heightIn(min = 32.dp)
											.padding(top = 12.dp)
											.padding(horizontal = 16.dp),
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.SpaceBetween
									) {
										Text(
											stringResource(R.string.title_appears_on),
											style = MaterialTheme.typography.titleMediumEmphasized,
											fontWeight = FontWeight(600)
										)
									}
								}
								itemsIndexed(
									items = appearsOnImmutable,
									key = { idx, song -> "appears_${song.id}_$idx" },
									contentType = { _, _ -> "appears_song" }
								) { index, song ->
									val download = downloadsMap[song.id]
									Box(modifier = horizontalModifier) {
										SongRow(
											modifier = Modifier.fillMaxWidth(),
											song = song,
											selected = selection == song,
											onClick = {
												if (player.uiState.value.currentSong?.id != song.id) {
													player.playNow(appearsOnImmutable, index)
												} else {
													player.togglePlay()
												}
											},
											onLongClick = { viewModel.selectSong(song) },
											onDismissRequest = { viewModel.clearSelection() },
											starredState = song.starredAt != null,
											onAddStar = viewModel::starSelectedSong,
											onRemoveStar = viewModel::unstarSelectedSong,
											download = download,
											onDownload = { downloadManager.downloadSong(song.id) },
											onCancelDownload = { downloadManager.cancelDownload(song.id) },
											onDeleteDownload = { downloadManager.deleteDownload(song.id) },
											onPlayNext = { player.playNextSingle(song) },
											onAddToQueue = { player.addToQueueSingle(song) },
											onShare = { shareId = song.id },
											isOnline = isReachable,
											rating = if (selection == song) selectedSongRating else (song.userRating ?: 0),
											onSetRating = viewModel::rateSelectedSong
										)
									}
								}
							}

							if (similarArtistsImmutable.isNotEmpty()) {
								item(key = "similar_artists", contentType = "carousel") {
									Box(modifier = horizontalModifier) {
										ArtCarousel(
											title = stringResource(R.string.title_similar_artists),
											items = similarArtistsImmutable,
											key = { it.id }
										) { artist ->
											ArtCarouselItem(
												coverArtId = artist.coverArtId,
												title = artist.name,
												subtitle = pluralStringResource(
													R.plurals.count_albums,
													artist.albumCount,
													artist.albumCount
												),
												contentDescription = null,
												onClick = dropUnlessResumed {
													backStack.add(Screen.ArtistDetail(artist.id))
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
		}

		ShareSheet(
			id = shareId,
			onDismissRequest = {
				shareId = null
				viewModel.clearSelection()
			}
		)

		if (playlistDialogShown) {
			PlaylistUpdateDialog(
				songIds = selectedAlbum?.songs.orEmpty().map { it.id }.toPersistentList(),
				onDismissRequest = { playlistDialogShown = false }
			)
		}
	}
}

fun truncateText(text: String, limit: Int): String {
	return if (text.length > limit) {
		text.take(limit) + "..."
	} else {
		text
	}
}

@Composable
private fun TopSongsList(
	songs: ImmutableList<DomainSong>,
	selectedSong: DomainSong?,
	selectedSongRating: Int,
	onSongSelected: (DomainSong?) -> Unit,
	onStarSong: () -> Unit,
	onRateSong: (Int) -> Unit,
	onUnstarSong: () -> Unit,
	onShareSong: (String) -> Unit,
	artistId: String
) {
	val backStack = LocalNavStack.current

	val reachabilityFlow = koinInject<ReachabilityFlow>()
	val isReachable by reachabilityFlow.isReachable.collectAsStateWithLifecycle()

	val downloadManager = koinInject<DownloadManager>()
	val downloadsMap by downloadManager.downloadsBySongId.collectAsStateWithLifecycle()

	val player = koinInject<PlayerRepository>()
	val chunks = remember(songs) { songs.chunked(3) }

	Row(
		modifier = Modifier
			.heightIn(min = 32.dp)
			.padding(top = 8.dp)
			.padding(horizontal = 16.dp)
			.fillMaxWidth(),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.SpaceBetween
	) {
		Text(
			stringResource(R.string.option_sort_frequent),
			style = MaterialTheme.typography.titleMediumEmphasized,
			fontWeight = FontWeight(600)
		)
		Text(
			stringResource(R.string.action_see_all),
			style = MaterialTheme.typography.labelLarge,
			color = MaterialTheme.colorScheme.primary,
			modifier = Modifier.clickable(onClick = dropUnlessResumed {
				backStack.add(
					Screen.SongList(
						nested = true,
						listType = DomainSongListType.ByArtist(artistId)
					)
				)
			})
		)
	}
	BoxWithConstraints(
		modifier = Modifier.fillMaxWidth()
	) {
		val columnWidth = maxWidth.coerceAtMost(600.dp)

		LazyRow(modifier = Modifier.fillMaxWidth()) {
			itemsIndexed(
				items = chunks,
				key = { chunkIdx, chunk -> "top_chunk_${chunk.firstOrNull()?.id ?: chunkIdx}" }
			) { chunkIdx, chunk ->
				Column(
					modifier = Modifier.width(columnWidth)
				) {
					chunk.forEachIndexed { inChunkIdx, song ->
						val index = chunkIdx * 3 + inChunkIdx
						val download = downloadsMap[song.id]
						SongRow(
							modifier = Modifier.fillMaxWidth(),
							song = song,
							selected = selectedSong == song,
							onClick = {
								if (player.uiState.value.currentSong?.id != song.id) {
									player.playNow(songs, index)
								} else {
									player.togglePlay()
								}
							},
							onLongClick = { onSongSelected(song) },
							onDismissRequest = { onSongSelected(null) },
							starredState = song.starredAt != null,
							onAddStar = onStarSong,
							onRemoveStar = onUnstarSong,
							download = download,
							onDownload = { downloadManager.downloadSong(song.id) },
							onCancelDownload = { downloadManager.cancelDownload(song.id) },
							onDeleteDownload = { downloadManager.deleteDownload(song.id) },
							onPlayNext = { player.playNextSingle(song) },
							onAddToQueue = { player.addToQueueSingle(song) },
							onShare = { onShareSong(song.id) },
							isOnline = isReachable,
							rating = selectedSongRating,
							onSetRating = onRateSong
						)
					}
				}
			}
		}
	}
}
