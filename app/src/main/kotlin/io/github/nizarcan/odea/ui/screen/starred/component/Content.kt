/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.starred.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.paging.compose.LazyPagingItems
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.database.entity.DownloadEntity
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainAlbumListType
import io.github.nizarcan.odea.domain.model.DomainArtist
import io.github.nizarcan.odea.domain.model.DomainArtistListType
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.DomainSongListType
import io.github.nizarcan.odea.domain.model.settings.ListViewMode
import io.github.nizarcan.odea.ui.component.common.ContentUnavailable
import io.github.nizarcan.odea.ui.component.common.SongRow
import io.github.nizarcan.odea.ui.component.layout.ArtCarousel
import io.github.nizarcan.odea.ui.component.layout.ArtCarouselItem
import io.github.nizarcan.odea.ui.component.layout.ArtGridPlaceholder
import io.github.nizarcan.odea.ui.component.sheet.ArtistSheet
import io.github.nizarcan.odea.ui.component.sheet.CollectionSheet
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.playlist.dialog.PlaylistUpdateDialog

@Composable
fun StarredScreenContent(
	innerPadding: PaddingValues,
	isLoading: Boolean = false,
	onSetShareId: (String) -> Unit,
	isOnline: Boolean = false,

	songs: LazyPagingItems<DomainSong>?,
	selectedSong: DomainSong?,
	selectedSongIsStarred: Boolean,
	selectedSongRating: Int,
	allDownloads: List<DownloadEntity>,
	onSelectSong: (DomainSong) -> Unit,
	onClearSongSelection: () -> Unit,
	onAddSongStar: () -> Unit,
	onRemoveSongStar: () -> Unit,
	onPlaySongNext: (DomainSong) -> Unit,
	onAddSongToQueue: (DomainSong) -> Unit,
	onPlaySong: (Int) -> Unit,
	onSetSongRating: (Int) -> Unit,
	onDownloadSong: (DomainSong) -> Unit,
	onCancelDownloadSong: (DomainSong) -> Unit,
	onDeleteDownloadSong: (DomainSong) -> Unit,

	// albums
	albums: LazyPagingItems<DomainAlbum>?,
	selectedAlbum: DomainAlbum?,
	selectedAlbumIsStarred: Boolean,
	selectedAlbumRating: Int,
	onSelectAlbum: (DomainAlbum) -> Unit,
	onClearAlbumSelection: () -> Unit,
	onStarSelectedAlbum: (Boolean) -> Unit,
	onRateSelectedAlbum: (Int) -> Unit,
	onPlayAlbumNext: () -> Unit,
	onAddAlbumToQueue: () -> Unit,

	// artists
	artists: LazyPagingItems<DomainArtist>?,
	selectedArtist: DomainArtist?,
	selectedArtistAlbums: List<DomainAlbum>?,
	selectedArtistIsStarred: Boolean,
	onSelectArtist: (DomainArtist) -> Unit,
	onClearArtistSelection: () -> Unit,
	onStarSelectedArtist: (Boolean) -> Unit,
	onPlayArtistNext: () -> Unit,
	onAddArtistToQueue: () -> Unit,
) {
	val gridState = rememberLazyGridState()
	val backStack = LocalNavStack.current

	val layoutDirection = LocalLayoutDirection.current
	val downloadsMap = remember(allDownloads) { allDownloads.associateBy { it.songId } }

	var songIdsToAddToPlaylist by rememberSaveable { mutableStateOf<ImmutableList<String>?>(null) }

	val scrollState = rememberScrollState()

	val songCount = songs?.itemCount ?: 0
	val albumCount = albums?.itemCount ?: 0
	val artistCount = artists?.itemCount ?: 0
	val totalCount = songCount + albumCount + artistCount

	Column(
		modifier = Modifier
			.fillMaxSize()
			.verticalScroll(state = scrollState),
		verticalArrangement = Arrangement.spacedBy(
			space = 12.dp,
			alignment = if (totalCount == 0 && !isLoading) Alignment.CenterVertically else Alignment.Top
		),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		if (totalCount == 0) {
			if (isLoading) {
				Column(
					modifier = Modifier.padding(innerPadding),
					verticalArrangement = Arrangement.spacedBy(12.dp)
				) {
					repeat(8) {
						ArtGridPlaceholder(viewMode = ListViewMode.List)
					}
				}
			} else {
				ContentUnavailable(
					label = stringResource(R.string.info_no_starred)
				)
			}
			return@Column
		}
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(
					start = innerPadding.calculateStartPadding(
						layoutDirection
					)
				)
				.padding(
					end = innerPadding.calculateEndPadding(
						layoutDirection
					)
				)
				.padding(
					bottom = innerPadding.calculateBottomPadding()
				), horizontalAlignment = Alignment.CenterHorizontally
		) {
			if (songCount > 0 && songs != null) {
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
						stringResource(R.string.title_songs),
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
									nested = true, listType = DomainSongListType.FrequentlyPlayed
								)
							)
						})
					)
				}
				val rowCount = remember(songCount) {
					songCount.coerceIn(1, 3)
				}
				val gridHeight = remember(rowCount) {
					when (rowCount) {
						1 -> 82.dp
						2 -> 164.dp
						else -> 246.dp
					}
				}
				LazyHorizontalGrid(
					rows = GridCells.Fixed(rowCount),
					state = gridState,
					flingBehavior = rememberSnapFlingBehavior(lazyGridState = gridState),
					modifier = Modifier
						.fillMaxWidth()
						.height(gridHeight)
				) {
					items(
						count = songCount,
						key = { index -> songs.peek(index)?.id ?: index }
					) { index ->
						val song = songs[index] ?: return@items

						val download = downloadsMap[song.id]
						SongRow(
							modifier = Modifier.weight(1f),
							song = song,
							selected = selectedSong == song,
							onClick = { onPlaySong(index) },
							onLongClick = { onSelectSong(song) },
							onDismissRequest = { onClearSongSelection() },
							starredState = if (selectedSong == song) selectedSongIsStarred else song.starredAt != null,
							onAddStar = onAddSongStar,
							onRemoveStar = onRemoveSongStar,
							download = download,
							onDownload = { onDownloadSong(song) },
							onCancelDownload = { onCancelDownloadSong(song) },
							onDeleteDownload = { onDeleteDownloadSong(song) },
							onPlayNext = { onPlaySongNext(song) },
							onAddToQueue = { onAddSongToQueue(song) },
							onShare = { onSetShareId(song.id) },
							isOnline = isOnline,
							rating = selectedSongRating,
							onSetRating = { onSetSongRating(it) })
					}
				}
			}
			if (albumCount > 0 && albums != null) {
				ArtCarousel(
					title = stringResource(R.string.title_albums),
					items = albums,
					destination = Screen.AlbumList(true, DomainAlbumListType.AlphabeticalByArtist),
					key = { it.id }
				) { album ->
					ArtCarouselItem(
						coverArtId = album.coverArtId,
						title = album.name ?: "[unknown album]",
						subtitle = album.artistName,
						contentDescription = null,
						onSelect = { onSelectAlbum(album) },
						onClick = dropUnlessResumed {
							backStack.add(Screen.CollectionDetail(album.id))
						})
					if (selectedAlbum == album) {
						CollectionSheet(
							onDismissRequest = { onClearAlbumSelection() },
							collection = album,
							starred = selectedAlbumIsStarred,
							onShare = { onSetShareId(album.id) },
							onPlayNext = onPlayAlbumNext,
							onAddToQueue = onAddAlbumToQueue,
							onSetStarred = { onStarSelectedAlbum(!selectedAlbumIsStarred) },
							onAddAllToPlaylist = {
								songIdsToAddToPlaylist = selectedAlbum.songs.map { it.id }.toImmutableList()
							},
							rating = selectedAlbumRating,
							onSetRating = onRateSelectedAlbum
						)
					}
				}
			}
			if (artistCount == 0 || artists == null) return@Column
			ArtCarousel(
				title = stringResource(R.string.title_artists),
				items = artists,
				destination = Screen.ArtistList(true, DomainArtistListType.AlphabeticalByName),
				key = { it.id }
			) { artist ->
				ArtCarouselItem(
					coverArtId = artist.coverArtId,
					title = artist.name,
					subtitle = pluralStringResource(
						R.plurals.count_albums, artist.albumCount, artist.albumCount
					),
					contentDescription = null,
					onSelect = { onSelectArtist(artist) },
					onClick = dropUnlessResumed {
						backStack.add(Screen.ArtistDetail(artist.id))
					})
				if (selectedArtist == artist) {
					ArtistSheet(
						onDismissRequest = onClearArtistSelection,
						artist = artist,
						onPlayNext = onPlayArtistNext,
						onAddToQueue = onAddArtistToQueue,
						onAddAllToPlaylist = {
							songIdsToAddToPlaylist =
								selectedArtistAlbums?.flatMap { album -> album.songs.map { it.id } }.orEmpty()
									.toImmutableList()
						},
						starred = selectedArtistIsStarred,
						onSetStarred = { onStarSelectedArtist(!selectedArtistIsStarred) })
				}
			}
		}
	}

	songIdsToAddToPlaylist?.let {
		PlaylistUpdateDialog(
			songIds = it, onDismissRequest = { songIdsToAddToPlaylist = null })
	}
}
