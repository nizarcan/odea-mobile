/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.nowPlaying.component.rows

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.domain.model.DomainExplicitStatus
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.playback.AudiobookPlaybackState
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.ui.component.common.MarqueeText
import io.github.nizarcan.odea.ui.component.common.SmallRatingRow
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.nowPlaying.component.controls.NowPlayingMoreButton
import io.github.nizarcan.odea.ui.screen.nowPlaying.component.controls.NowPlayingStarButton
import io.github.nizarcan.odea.ui.util.InlineExplicitIconLarge
import io.github.nizarcan.odea.ui.util.appendArtists

@Composable
fun NowPlayingInfoRow(
	songIsStarred: Boolean,
	onSetSongIsStarred: (Boolean) -> Unit,
	songRating: Int,
	onSetSongRating: (Int) -> Unit
) {
	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()
	val audiobookState by player.audiobookState.collectAsStateWithLifecycle()

	if (audiobookState.isBook) {
		NowPlayingAudiobookInfoRow(
			song = playerState.currentSong,
			audiobookState = audiobookState
		)
		return
	}

	val backStack = LocalNavStack.current
	val song = playerState.currentSong
	Row(
		modifier = Modifier
			.padding(horizontal = 16.dp)
			.padding(bottom = 6.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(8.dp)
	) {
		AnimatedContent(
			targetState = song,
			transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) },
			modifier = Modifier.weight(1f)
		) { currentSong ->
			Column {
				currentSong?.let { song ->
					MarqueeText(
						text = buildAnnotatedString {
							append(song.title)
							if (song.explicitStatus == DomainExplicitStatus.Explicit) {
								append(" ")
								appendInlineContent("InlineExplicitIcon")
							}
						},
						inlineContent = InlineExplicitIconLarge,
						modifier = Modifier.clickable(onClick = dropUnlessResumed {
							song.albumId?.let {
								backStack.removeLastOrNull()

								val lastScreen = backStack.lastOrNull()
								val isSameAlbum =
									lastScreen is Screen.CollectionDetail && lastScreen.collectionId == song.albumId

								if (!isSameAlbum) {
									backStack.add(
										Screen.CollectionDetail(
											playerState.currentCollection?.id
												?: return@dropUnlessResumed
										)
									)
								}
							}
						}),
						style = MaterialTheme.typography.bodyLarge
							.copy(
								fontSize = MaterialTheme.typography.bodyLarge.fontSize * 1.1
							),
					)
				}
				val notPlayingString = stringResource(R.string.info_not_playing)
				MarqueeText(
					modifier = Modifier.clickable(
						currentSong != null,
						onClick = dropUnlessResumed {
							currentSong?.artistId?.let { id ->
								backStack.remove(Screen.NowPlaying)
								backStack.add(Screen.ArtistDetail(id))
							}
						}
					),
					style = MaterialTheme.typography.bodyMedium
						.copy(
							color = MaterialTheme.colorScheme.onSurfaceVariant,
							fontSize = MaterialTheme.typography.bodyMedium.fontSize * 1.1
						),
					text = buildAnnotatedString {
						if (currentSong != null) {
							appendArtists(
								artists = currentSong.artists,
								onClick = {
									backStack.remove(Screen.NowPlaying)
									backStack.add(Screen.ArtistDetail(it))
								}
							)
						} else {
							append(notPlayingString)
						}
					}
				)
				if (songRating != 0) {
					SmallRatingRow(
						rating = songRating,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				}
			}
		}
		Row(
			horizontalArrangement = Arrangement.spacedBy(10.dp)
		) {
			NowPlayingStarButton(
				songIsStarred = songIsStarred,
				onSetSongIsStarred = onSetSongIsStarred
			)
			NowPlayingMoreButton(
				songRating = songRating,
				onSetSongRating = onSetSongRating
			)
		}
	}
}

/**
 * Audiobook info row: the current chapter is the title, the book and author are the subtitle.
 * Ratings and the star are music concepts and are not shown; the only action is the more menu.
 */
@Composable
private fun NowPlayingAudiobookInfoRow(
	song: DomainSong?,
	audiobookState: AudiobookPlaybackState
) {
	val backStack = LocalNavStack.current
	val bookTitle = song?.albumTitle ?: song?.title.orEmpty()
	val title = audiobookState.currentChapter?.title ?: bookTitle

	Row(
		modifier = Modifier
			.padding(horizontal = 16.dp)
			.padding(bottom = 6.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(8.dp)
	) {
		Column(modifier = Modifier.weight(1f)) {
			AnimatedContent(
				targetState = title,
				transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(200)) }
			) { currentTitle ->
				MarqueeText(
					text = buildAnnotatedString { append(currentTitle) },
					modifier = Modifier.clickable(
						enabled = song?.albumId != null,
						onClick = dropUnlessResumed {
							song?.albumId?.let { albumId ->
								backStack.remove(Screen.NowPlaying)
								backStack.add(Screen.BookDetail(albumId))
							}
						}
					),
					style = MaterialTheme.typography.bodyLarge
						.copy(
							fontSize = MaterialTheme.typography.bodyLarge.fontSize * 1.1
						),
				)
			}
			MarqueeText(
				text = buildAnnotatedString {
					append(bookTitle)
					val author = song?.artistName
					if (!author.isNullOrBlank()) {
						append(" · ")
						append(author)
					}
				},
				style = MaterialTheme.typography.bodyMedium
					.copy(
						color = MaterialTheme.colorScheme.onSurfaceVariant,
						fontSize = MaterialTheme.typography.bodyMedium.fontSize * 1.1
					),
			)
		}
		Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
			NowPlayingMoreButton(
				songRating = 0,
				onSetSongRating = {}
			)
		}
	}
}
