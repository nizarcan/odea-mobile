/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.component.layout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.domain.playback.AudiobookPlaybackState
import kotlin.time.Duration.Companion.seconds
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.model.settings.MiniPlayerProgressStyle
import io.github.nizarcan.odea.domain.model.settings.MiniPlayerStyle
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.ui.component.common.CoverArt
import io.github.nizarcan.odea.ui.component.common.MarqueeText
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.filled.Note
import io.github.nizarcan.odea.icons.filled.SkipNext
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.util.appendArtists
import io.github.nizarcan.odea.ui.util.playPauseIconPainter
import io.github.nizarcan.odea.util.toHoursMinutesSeconds

object MiniPlayerDefaults {
	val DetachedContainerShadowRadius = 10.dp
	val UnifiedContainerShadowRadius = 8.dp

	val InterItemSpacing = 10.dp

	val UnifiedInterButtonSpacing = 12.dp
	val DetachedInterButtonSpacing = 8.dp

	val UnifiedContentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
	val DetachedContentPadding = PaddingValues(10.dp)

	val DetachedContainerPadding = PaddingValues(
		start = 12.dp,
		end = 12.dp,
		bottom = 6.dp
	)
	val UnifiedContainerPadding = PaddingValues(0.dp)

	val UnifiedCoverArtSize = 50.dp
	val DetachedCoverArtSize = 48.dp

	val UnifiedButtonIconSize = 32.dp
	val DetachedButtonIconSize = 24.dp

	@Composable
	fun colors(
		containerColor: Color = Color.Unspecified
	) = MiniPlayerColors(
		containerColor = containerColor.takeOrElse { NavigationBarDefaults.containerColor }
	)

	@Composable
	fun buttonColors() = IconButtonDefaults.iconButtonVibrantColors()

	@Composable
	fun shapes(
		detachedShape: Shape? = null,
		unifiedShape: Shape? = null,
		coverShape: Shape? = null,
		loadingCoverShape: Shape? = null
	) = MiniPlayerShapes(
		detachedShape = detachedShape ?: RoundedCornerShape(16.dp),
		unifiedShape = unifiedShape ?: RectangleShape,
		coverShape = coverShape ?: RoundedCornerShape(8.dp),
		loadingCoverShape = loadingCoverShape ?: RoundedCornerShape(46.dp)
	)
}

data class MiniPlayerColors(
	val containerColor: Color
)

data class MiniPlayerShapes(
	val detachedShape: Shape,
	val unifiedShape: Shape,
	val coverShape: Shape,
	val loadingCoverShape: Shape
)

@Composable
fun MiniPlayer(
	modifier: Modifier = Modifier,
	colors: MiniPlayerColors = MiniPlayerDefaults.colors(),
	shapes: MiniPlayerShapes = MiniPlayerDefaults.shapes(),
	enabled: Boolean = true
) {
	val backStack = LocalNavStack.current

	val player = koinInject<PlayerRepository>()
	val playerState by player.uiState.collectAsStateWithLifecycle()
	val audiobookState by player.audiobookState.collectAsStateWithLifecycle()
	val song = playerState.currentSong
	val isBook = audiobookState.isBook
	val isInteractive = enabled && song != null

	val preferenceManager = koinInject<PreferenceManager>()
	val isDetached = preferenceManager.miniPlayerStyle == MiniPlayerStyle.Detached

	val skipBackDescription = stringResource(
		R.string.action_skip_back,
		preferenceManager.skipBackSeconds
	)

	val containerShadowRadius = if (isDetached)
		MiniPlayerDefaults.DetachedContainerShadowRadius
	else MiniPlayerDefaults.UnifiedContainerShadowRadius
	val contentPadding = if (isDetached)
		MiniPlayerDefaults.DetachedContentPadding
	else MiniPlayerDefaults.UnifiedContentPadding
	val containerPadding = if (isDetached)
		MiniPlayerDefaults.DetachedContainerPadding
	else MiniPlayerDefaults.UnifiedContainerPadding
	val interButtonSpacing = if (isDetached)
		MiniPlayerDefaults.DetachedInterButtonSpacing
	else MiniPlayerDefaults.UnifiedInterButtonSpacing
	val shape = if (isDetached)
		shapes.detachedShape
	else shapes.unifiedShape
	val coverArtShape = if (playerState.isLoading)
		shapes.loadingCoverShape
	else shapes.coverShape
	val coverArtSize = if (isDetached)
		MiniPlayerDefaults.DetachedCoverArtSize
	else MiniPlayerDefaults.UnifiedCoverArtSize
	val buttonIconSize = if (isDetached)
		MiniPlayerDefaults.DetachedButtonIconSize
	else MiniPlayerDefaults.UnifiedButtonIconSize

	Box(
		modifier = modifier
			.padding(containerPadding)
			.dropShadow(
				shape = shape,
				shadow = Shadow(radius = containerShadowRadius, alpha = 0.25f)
			)
			.fillMaxWidth()
			.clip(shape)
			.background(colors.containerColor)
			.clickable(
				onClick = dropUnlessResumed {
					if (Screen.NowPlaying !in backStack) {
						backStack.add(Screen.NowPlaying)
					}
				},
				enabled = enabled
			)
	) {
		when (preferenceManager.miniPlayerProgressStyle) {
			MiniPlayerProgressStyle.Line -> {
				val alignment = if (isDetached) Alignment.BottomStart else Alignment.TopStart
				MiniPlayerProgressIndicator(
					player = player,
					audiobookState = audiobookState,
					isBook = isBook,
					style = MiniPlayerProgressStyle.Line,
					modifier = Modifier.align(alignment),
					contentAlignment = alignment,
					enabled = isInteractive
				)
			}

			MiniPlayerProgressStyle.Overlay -> {
				MiniPlayerProgressIndicator(
					player = player,
					audiobookState = audiobookState,
					isBook = isBook,
					style = MiniPlayerProgressStyle.Overlay,
					modifier = Modifier.matchParentSize(),
					contentAlignment = Alignment.TopStart,
					enabled = isInteractive
				)
			}

			MiniPlayerProgressStyle.Hidden -> {}
		}

		Row(
			modifier = Modifier.fillMaxWidth().padding(contentPadding),
			horizontalArrangement = Arrangement.spacedBy(MiniPlayerDefaults.InterItemSpacing),
			verticalAlignment = Alignment.CenterVertically
		) {
			Box(contentAlignment = Alignment.Center) {
				CoverArt(
					modifier = Modifier
						.size(coverArtSize)
						.padding(if (playerState.isLoading) 8.dp else 0.dp),
					coverArtId = song?.coverArtId,
					shape = coverArtShape
				)
				if (song?.coverArtId == null) {
					Icon(
						imageVector = Icons.Filled.Note,
						contentDescription = null,
						tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
					)
				}
				this@Row.AnimatedVisibility(
					visible = playerState.isLoading,
					modifier = Modifier.matchParentSize(),
					enter = scaleIn(MaterialTheme.motionScheme.defaultSpatialSpec())
						+ fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
					exit = scaleOut(MaterialTheme.motionScheme.defaultSpatialSpec())
						+ fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())
				) {
					CircularProgressIndicator(
						modifier = Modifier.matchParentSize(),
						trackColor = MaterialTheme.colorScheme.primaryContainer
					)
				}
			}

			Column(modifier = Modifier.weight(1f)) {
				if (isBook) {
					MarqueeText(
						text = audiobookState.currentChapter?.title
							?: song?.albumTitle
							?: song?.title.orEmpty(),
						style = MaterialTheme.typography.bodyMedium
					)
					val bookTitle = song?.albumTitle ?: song?.title.orEmpty()
					MiniPlayerBookSubtitle(
						player = player,
						audiobookState = audiobookState,
						bookTitle = bookTitle
					)
					return@Column
				}
				song?.title?.let { title ->
					MarqueeText(
						text = title,
						style = MaterialTheme.typography.bodyMedium
					)
				}
				val notPlayingString = stringResource(R.string.info_not_playing)
				val artistText = remember(song?.artists, notPlayingString) {
					buildAnnotatedString {
						if (song != null) {
							appendArtists(song.artists)
						} else {
							append(notPlayingString)
						}
					}
				}
				MarqueeText(
					text = artistText,
					style = MaterialTheme.typography.bodyMedium.copy(
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				)
			}

			Row(
				horizontalArrangement = Arrangement.spacedBy(interButtonSpacing),
				verticalAlignment = Alignment.CenterVertically
			) {
				if (isBook) {
					IconButton(
						onClick = player::skipBackward,
						enabled = isInteractive,
						colors = MiniPlayerDefaults.buttonColors()
					) {
						Text(
							text = "-${preferenceManager.skipBackSeconds}s",
							style = MaterialTheme.typography.labelLarge,
							color = MaterialTheme.colorScheme.onSurface,
							modifier = Modifier.semantics {
								stateDescription = skipBackDescription
							}
						)
					}
				}
				IconButton(
					onClick = player::togglePlay,
					enabled = isInteractive,
					colors = MiniPlayerDefaults.buttonColors()
				) {
					val painter = playPauseIconPainter(playerState.isPaused)
					val description = stringResource(
						if (playerState.isPaused)
							R.string.action_play
						else R.string.action_pause
					)
					Icon(
						painter = painter,
						contentDescription = description,
						modifier = Modifier.size(buttonIconSize)
					)
				}
				if (!isBook) {
					IconButton(
						onClick = player::next,
						enabled = isInteractive,
						colors = MiniPlayerDefaults.buttonColors()
					) {
						Icon(
							imageVector = Icons.Filled.SkipNext,
							contentDescription = stringResource(R.string.action_next_song),
							modifier = Modifier.size(buttonIconSize)
						)
					}
				}
			}
		}
	}
}

@Composable
private fun MiniPlayerBookSubtitle(
	player: PlayerRepository,
	audiobookState: AudiobookPlaybackState,
	bookTitle: String
) {
	val bookPositionSeconds by remember(player) {
		player.bookPosition.map { it.inWholeSeconds }.distinctUntilChanged()
	}.collectAsStateWithLifecycle(initialValue = player.bookPosition.value.inWholeSeconds)

	val remaining = audiobookState.remainingAt(bookPositionSeconds.seconds).toHoursMinutesSeconds()
	MarqueeText(
		text = if (audiobookState.hasChapters) {
			stringResource(
				R.string.audiobook_mini_chapter_subtitle,
				remaining,
				bookTitle
			)
		} else {
			stringResource(R.string.audiobook_mini_book_left, remaining)
		},
		style = MaterialTheme.typography.bodyMedium.copy(
			color = MaterialTheme.colorScheme.onSurfaceVariant
		)
	)
}

@Composable
private fun MiniPlayerProgressIndicator(
	player: PlayerRepository,
	audiobookState: AudiobookPlaybackState,
	isBook: Boolean,
	style: MiniPlayerProgressStyle,
	modifier: Modifier = Modifier,
	contentAlignment: Alignment,
	enabled: Boolean
) {
	val progressState = if (isBook) {
		val bookPosition by player.bookPosition.collectAsStateWithLifecycle()
		audiobookState.progressFractionAt(bookPosition)
	} else {
		val trackProgress by player.progress.collectAsStateWithLifecycle()
		trackProgress
	}

	when (style) {
		MiniPlayerProgressStyle.Line -> LineProgressBar(
			modifier = modifier,
			progress = { progressState },
			enabled = enabled
		)

		MiniPlayerProgressStyle.Overlay -> OverlayProgressBar(
			modifier = modifier,
			progress = { progressState }
		)

		MiniPlayerProgressStyle.Hidden -> {}
	}
}

@Composable
private fun LineProgressBar(
	modifier: Modifier = Modifier,
	progress: () -> Float,
	enabled: Boolean
) {
	val color = MaterialTheme.colorScheme.primary
	Box(
		modifier = modifier
			.fillMaxWidth()
			.height(3.dp)
			.drawBehind {
				if (!enabled) return@drawBehind
				val fraction = progress().coerceIn(0f, 1f)
				if (fraction > 0f) {
					drawRect(
						color = color,
						size = size.copy(width = size.width * fraction)
					)
				}
			}
	)
}

@Composable
private fun OverlayProgressBar(
	modifier: Modifier = Modifier,
	progress: () -> Float
) {
	val fillColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
	Box(
		modifier = modifier.drawBehind {
			val fraction = progress().coerceIn(0f, 1f)
			if (fraction > 0f) {
				drawRect(
					color = fillColor,
					size = size.copy(width = size.width * fraction)
				)
			}
		}
	)
}
