/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.nowPlaying.component.sheet

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.model.DomainChapter
import io.github.nizarcan.odea.domain.playback.playedChapters
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.filled.Play
import io.github.nizarcan.odea.icons.outlined.Check
import io.github.nizarcan.odea.util.toHoursMinutesSeconds
import kotlin.time.Duration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterSheet(
	chapters: List<DomainChapter>,
	currentChapterIndex: Int,
	bookPosition: Duration,
	onChapterSelected: (Int) -> Unit,
	onDismissRequest: () -> Unit
) {
	val listState = rememberLazyListState()
	val played = remember(chapters, currentChapterIndex) {
		playedChapters(chapters, bookPosition)
	}

	// Open at the current chapter instead of at the top of a 30+ chapter list.
	LaunchedEffect(currentChapterIndex) {
		if (currentChapterIndex >= 0) {
			listState.scrollToItem((currentChapterIndex - 2).coerceAtLeast(0))
		}
	}

	ModalBottomSheet(
		onDismissRequest = onDismissRequest
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(bottom = 16.dp)
		) {
			Text(
				text = stringResource(R.string.title_chapters),
				style = MaterialTheme.typography.titleLarge,
				modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
			)

			LazyColumn(
				modifier = Modifier.fillMaxWidth(),
				state = listState,
				verticalArrangement = Arrangement.spacedBy(2.dp)
			) {
				itemsIndexed(
					items = chapters,
					key = { index, chapter -> "${chapter.id}_$index" },
					contentType = { _, _ -> "chapter" }
				) { index, chapter ->
					val isCurrent = index == currentChapterIndex
					val isPlayed = index in played

					ListItem(
						modifier = Modifier
							.fillMaxWidth()
							.clickable { onChapterSelected(index) },
						colors = ListItemDefaults.colors(
							containerColor = if (isCurrent) {
								MaterialTheme.colorScheme.secondaryContainer
							} else {
								MaterialTheme.colorScheme.surface
							}
						),
						leadingContent = {
							if (isCurrent) {
								Icon(
									imageVector = Icons.Filled.Play,
									contentDescription = null,
									tint = MaterialTheme.colorScheme.primary
								)
							} else if (isPlayed) {
								Icon(
									imageVector = Icons.Outlined.Check,
									contentDescription = null,
									tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
								)
							} else {
								Text(
									text = "${index + 1}",
									style = MaterialTheme.typography.labelLarge,
									color = MaterialTheme.colorScheme.onSurfaceVariant
								)
							}
						},
						trailingContent = {
							Text(
								text = chapter.duration.toHoursMinutesSeconds(),
								style = MaterialTheme.typography.labelMedium,
								color = MaterialTheme.colorScheme.onSurfaceVariant
							)
						}
					) {
						Text(
							text = chapter.title,
							style = MaterialTheme.typography.bodyLarge,
							color = if (isCurrent) {
								MaterialTheme.colorScheme.primary
							} else if (isPlayed) {
								MaterialTheme.colorScheme.onSurfaceVariant
							} else {
								MaterialTheme.colorScheme.onSurface
							}
						)
					}
				}
			}
		}
	}
}
