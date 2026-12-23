/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.nowPlaying.component.controls

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import kotlinx.collections.immutable.persistentListOf
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.designsystem.theme.OdeaTheme
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.outlined.Bedtime
import io.github.nizarcan.odea.icons.outlined.LibraryBooks
import io.github.nizarcan.odea.icons.outlined.MoreHoriz
import io.github.nizarcan.odea.icons.outlined.Speed
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.ui.component.dialog.ShareSheet
import io.github.nizarcan.odea.ui.component.sheet.SleepTimerSheet
import io.github.nizarcan.odea.ui.component.sheet.SongSheet
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.playlist.dialog.PlaylistUpdateDialog
import io.github.nizarcan.odea.ui.util.rememberColorSchemeFromCoverArt

@Composable
fun NowPlayingMoreButton(
	songRating: Int,
	onSetSongRating: (Int) -> Unit
) {
	val backStack = LocalNavStack.current
	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()
	val audiobookState by player.audiobookState.collectAsStateWithLifecycle()
	val song = playerState.currentSong
	var expanded by remember { mutableStateOf(false) }
	var sleepTimerSheetShown by rememberSaveable { mutableStateOf(false) }
	var playlistDialogShown by rememberSaveable { mutableStateOf(false) }
	var shareId by remember { mutableStateOf<String?>(null) }
	val colorScheme = rememberColorSchemeFromCoverArt(song?.coverArtId)
	val isBook = audiobookState.isBook

	IconButton(
		onClick = {
			expanded = true
		},
		colors = IconButtonDefaults.filledTonalIconButtonColors(),
		modifier = Modifier.size(32.dp),
		enabled = song != null
	) {
		Icon(
			imageVector = Icons.Outlined.MoreHoriz,
			contentDescription = stringResource(R.string.action_more)
		)
	}

	if (isBook) {
		// Books have no playlists, lyrics, album or share targets: only the book itself, the sleep
		// timer and playback speed make sense here.
		if (expanded && song != null) {
			OdeaTheme(colorScheme) {
				AudiobookMoreSheet(
					onDismissRequest = { expanded = false },
					onGoToBook = dropUnlessResumed {
						expanded = false
						val albumId = song.albumId ?: return@dropUnlessResumed
						backStack.remove(Screen.NowPlaying)
						backStack.add(Screen.BookDetail(albumId))
					},
					onSleepTimer = {
						expanded = false
						sleepTimerSheetShown = true
					},
					onPlaybackSpeed = {
						expanded = false
						backStack.add(Screen.PlaybackSpeed)
					}
				)
			}
		}

		if (sleepTimerSheetShown) {
			OdeaTheme(colorScheme) {
				SleepTimerSheet(
					onDismissRequest = { sleepTimerSheetShown = false }
				)
			}
		}

		return
	}

	if (expanded && song != null) {
		OdeaTheme(colorScheme) {
			SongSheet(
				onDismissRequest = { expanded = false },
				song = song,
				isPlaylist = playerState.currentCollection is DomainPlaylist,
				onInstantMix = if (song.id.startsWith("radio_")) null else {
					{ player.playInstantMix(song) }
				},
				onViewAlbum = dropUnlessResumed {
					playerState.currentCollection?.let { collection ->
						backStack.remove(Screen.NowPlaying)
						backStack.add(Screen.CollectionDetail(collection.id))
					}
				},
				onViewArtist = dropUnlessResumed {
					backStack.remove(Screen.NowPlaying)
					backStack.add(Screen.ArtistDetail(song.artistId))
				},
				onShare = {
					shareId = song.id
				},
				onAddToPlaylist = {
					playlistDialogShown = true
				},
				onTrackInfo = dropUnlessResumed {
					expanded = false
					backStack.add(Screen.SongDetailSheet(songId = song.id, coverArtId = song.coverArtId))
				},
				rating = songRating,
				onSetRating = onSetSongRating,
				showSleepTimer = true,
				onSleepTimer = {
					expanded = false
					sleepTimerSheetShown = true
				},
				showPlaybackSpeed = true,
				onPlaybackSpeed = {
					expanded = false
					backStack.add(Screen.PlaybackSpeed)
				}
			)
		}
	}

	if (sleepTimerSheetShown) {
		OdeaTheme(colorScheme) {
			SleepTimerSheet(
				onDismissRequest = { sleepTimerSheetShown = false }
			)
		}
	}

	if (playlistDialogShown && song != null) {
		OdeaTheme(colorScheme) {
			PlaylistUpdateDialog(
				songIds = persistentListOf(song.id),
				onDismissRequest = { playlistDialogShown = false }
			)
		}
	}

	OdeaTheme(colorScheme) {
		ShareSheet(
			id = shareId,
			onDismissRequest = { shareId = null }
		)
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudiobookMoreSheet(
	onDismissRequest: () -> Unit,
	onGoToBook: () -> Unit,
	onSleepTimer: () -> Unit,
	onPlaybackSpeed: () -> Unit
) {
	val colors = ListItemDefaults.colors(
		containerColor = Color.Transparent,
		trailingIconColor = MaterialTheme.colorScheme.onSurface,
		headlineColor = MaterialTheme.colorScheme.onSurface
	)
	val contentPadding = PaddingValues(horizontal = 16.dp)

	ModalBottomSheet(
		onDismissRequest = onDismissRequest,
		dragHandle = null,
		containerColor = MaterialTheme.colorScheme.surface,
		sheetState = rememberBottomSheetState(
			initialValue = SheetValue.Hidden,
			enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
		),
		contentWindowInsets = {
			BottomSheetDefaults.modalWindowInsets.add(
				WindowInsets(left = 8.dp, right = 8.dp)
			)
		}
	) {
		Spacer(Modifier.height(16.dp))
		HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 2.dp))

		Column(Modifier.padding(bottom = 16.dp)) {
			ListItem(
				content = { Text(stringResource(R.string.audiobook_go_to_book)) },
				leadingContent = { Icon(Icons.Outlined.LibraryBooks, null) },
				onClick = onGoToBook,
				colors = colors,
				contentPadding = contentPadding
			)
			ListItem(
				content = { Text(stringResource(R.string.action_sleep_timer)) },
				leadingContent = { Icon(Icons.Outlined.Bedtime, null) },
				onClick = onSleepTimer,
				colors = colors,
				contentPadding = contentPadding
			)
			ListItem(
				content = { Text(stringResource(R.string.option_playback_speed)) },
				leadingContent = { Icon(Icons.Outlined.Speed, null) },
				onClick = dropUnlessResumed { onPlaybackSpeed() },
				colors = colors,
				contentPadding = contentPadding
			)
		}
	}
}
