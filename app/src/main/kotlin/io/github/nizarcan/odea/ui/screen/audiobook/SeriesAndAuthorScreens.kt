/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.audiobook

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalBottomBarScrollManager
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.di.LocalSizeClass
import io.github.nizarcan.odea.domain.audiobook.formatTimeLeft
import io.github.nizarcan.odea.domain.audiobook.htmlToPlainText
import io.github.nizarcan.odea.domain.audiobook.nextUpInSeries
import io.github.nizarcan.odea.domain.audiobook.progressPercent
import io.github.nizarcan.odea.domain.audiobook.remainingDuration
import io.github.nizarcan.odea.domain.audiobook.sequenceIn
import io.github.nizarcan.odea.domain.model.audiobook.DomainBook
import io.github.nizarcan.odea.domain.model.settings.BottomBarVisibilityMode
import io.github.nizarcan.odea.domain.repository.AuthorRepository
import io.github.nizarcan.odea.domain.repository.BookRepository
import io.github.nizarcan.odea.domain.repository.SeriesRepository
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.filled.Play
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.ui.component.common.CoverArt
import io.github.nizarcan.odea.ui.component.layout.ArtGrid
import io.github.nizarcan.odea.ui.component.layout.NestedTopBar
import io.github.nizarcan.odea.ui.component.layout.RootBottomBar
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.audiobook.component.AuthorAvatar
import io.github.nizarcan.odea.ui.screen.audiobook.component.BookArtGridItem
import io.github.nizarcan.odea.ui.util.withoutTop

@Composable
fun SeriesDetailScreen(seriesId: String) {
	val seriesRepository = koinInject<SeriesRepository>()
	val bookRepository = koinInject<BookRepository>()
	val player = koinInject<PlayerRepository>()
	val preferenceManager = koinInject<PreferenceManager>()
	val sizeClass = LocalSizeClass.current
	val scrollManager = LocalBottomBarScrollManager.current
	val backStack = LocalNavStack.current
	val scope = rememberCoroutineScope()
	val preferBottomBar =
		preferenceManager.bottomBarVisibilityMode == BottomBarVisibilityMode.AllScreens

	val series by seriesRepository.series(seriesId)
		.collectAsStateWithLifecycle(initialValue = null)

	val play: (DomainBook) -> Unit = { book ->
		scope.launch {
			bookRepository.album(book.id)?.let { player.playNow(it, resume = true) }
		}
	}

	Scaffold(
		topBar = {
			NestedTopBar(title = {
				Text(
					text = series?.name.orEmpty(),
					maxLines = 1,
					overflow = TextOverflow.Ellipsis
				)
			})
		},
		bottomBar = {
			if (sizeClass.widthSizeClass < WindowWidthSizeClass.Medium && preferBottomBar) {
				RootBottomBar(scrolled = scrollManager.isTriggered)
			}
		}
	) { innerPadding ->
		val value = series
		if (value == null) {
			return@Scaffold
		}

		val nextUp = remember(value.books, value.id) { nextUpInSeries(value.books, value.id) }
		val started = remember(value.books) { value.books.count { it.progress != null } }
		val description = remember(value.description) { htmlToPlainText(value.description) }

		LazyColumn(
			modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
			contentPadding = innerPadding.withoutTop() + PaddingValues(bottom = 24.dp)
		) {
			item(key = "header", contentType = "header") {
				Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
					if (description != null) {
						Text(
							text = description,
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
							maxLines = 4,
							overflow = TextOverflow.Ellipsis
						)
						Spacer(Modifier.height(8.dp))
					}
					Text(
						text = stringResource(
							R.string.audiobook_series_progress,
							started,
							value.books.size
						),
						style = MaterialTheme.typography.labelLarge,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				}
			}

			nextUp?.let { upcoming ->
				item(key = "next_up") {
					NextUpCard(
						book = upcoming.book,
						isContinue = upcoming.isContinue,
						onPlay = { play(upcoming.book) },
						onOpen = { backStack.add(Screen.BookDetail(upcoming.book.id)) }
					)
				}
			}

			items(value.books, key = { it.id }) { book ->
				SeriesBookRow(
					book = book,
					seriesId = value.id,
					onClick = { backStack.add(Screen.BookDetail(book.id)) }
				)
			}
		}
	}
}

@Composable
private fun NextUpCard(
	book: DomainBook,
	isContinue: Boolean,
	onPlay: () -> Unit,
	onOpen: () -> Unit
) {
	Card(
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 20.dp, vertical = 8.dp),
		colors = CardDefaults.cardColors(
			containerColor = MaterialTheme.colorScheme.primaryContainer
		)
	) {
		Column(modifier = Modifier.padding(16.dp)) {
			Text(
				text = stringResource(
					if (isContinue) R.string.audiobook_continue else R.string.audiobook_next_up
				),
				style = MaterialTheme.typography.labelLarge,
				color = MaterialTheme.colorScheme.onPrimaryContainer
			)
			Spacer(Modifier.height(8.dp))
			Row(
				horizontalArrangement = Arrangement.spacedBy(12.dp),
				verticalAlignment = Alignment.CenterVertically
			) {
				CoverArt(
					modifier = Modifier
						.size(64.dp)
						.clip(RoundedCornerShape(12.dp))
						.clickable(onClick = onOpen),
					coverArtId = book.coverArtId,
					contentDescription = book.title
				)
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = book.title,
						style = MaterialTheme.typography.titleMedium,
						fontWeight = FontWeight.SemiBold,
						color = MaterialTheme.colorScheme.onPrimaryContainer,
						maxLines = 2,
						overflow = TextOverflow.Ellipsis
					)
					Text(
						text = if (isContinue) {
							"${progressPercent(book)}% · ${
								stringResource(
									R.string.audiobook_time_left,
									formatTimeLeft(remainingDuration(book))
								)
							}"
						} else {
							stringResource(
								R.string.audiobook_time_left,
								formatTimeLeft(remainingDuration(book))
							)
						},
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
					)
				}
				Button(onClick = onPlay, shape = CircleShape) {
					Icon(
						imageVector = Icons.Filled.Play,
						contentDescription = stringResource(R.string.action_play),
						modifier = Modifier.size(18.dp)
					)
				}
			}
		}
	}
}

@Composable
private fun SeriesBookRow(book: DomainBook, seriesId: String, onClick: () -> Unit) {
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.clickable(onClick = onClick)
			.padding(horizontal = 20.dp, vertical = 8.dp),
		horizontalArrangement = Arrangement.spacedBy(12.dp),
		verticalAlignment = Alignment.CenterVertically
	) {
		Box(
			modifier = Modifier.width(28.dp),
			contentAlignment = Alignment.Center
		) {
			Text(
				text = book.sequenceIn(seriesId)?.takeIf { it.isNotBlank() } ?: "–",
				style = MaterialTheme.typography.titleMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				textAlign = TextAlign.Center
			)
		}
		CoverArt(
			modifier = Modifier
				.size(56.dp)
				.clip(RoundedCornerShape(10.dp)),
			coverArtId = book.coverArtId,
			contentDescription = book.title
		)
		Column(modifier = Modifier.weight(1f)) {
			Text(
				text = book.title,
				style = MaterialTheme.typography.bodyLarge,
				fontWeight = FontWeight.SemiBold,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis
			)
			val progress = book.progress
			when {
				progress == null -> Text(
					text = stringResource(
						R.string.audiobook_time_left,
						formatTimeLeft(book.duration)
					),
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)

				progress.isFinished -> Text(
					text = stringResource(R.string.audiobook_filter_finished),
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.primary
				)

				else -> {
					LinearProgressIndicator(
						progress = { progressPercent(book) / 100f },
						modifier = Modifier
							.fillMaxWidth()
							.padding(top = 4.dp)
							.height(3.dp),
						drawStopIndicator = {}
					)
					Text(
						text = "${
							progressPercent(book)
						}% · ${
							stringResource(
								R.string.audiobook_time_left,
								formatTimeLeft(remainingDuration(book))
							)
						}",
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				}
			}
		}
	}
}

@Composable
fun BookAuthorDetailScreen(authorId: String) {
	val authorRepository = koinInject<AuthorRepository>()
	val preferenceManager = koinInject<PreferenceManager>()
	val sizeClass = LocalSizeClass.current
	val scrollManager = LocalBottomBarScrollManager.current
	val backStack = LocalNavStack.current
	val gridState = rememberLazyGridState()
	val author by authorRepository.author(authorId)
		.collectAsStateWithLifecycle(initialValue = null)
	var bioExpanded by rememberSaveable { mutableStateOf(false) }
	val preferBottomBar =
		preferenceManager.bottomBarVisibilityMode == BottomBarVisibilityMode.AllScreens

	Scaffold(
		topBar = {
			NestedTopBar(title = {
				Text(
					text = author?.name.orEmpty(),
					maxLines = 1,
					overflow = TextOverflow.Ellipsis
				)
			})
		},
		bottomBar = {
			if (sizeClass.widthSizeClass < WindowWidthSizeClass.Medium && preferBottomBar) {
				RootBottomBar(scrolled = scrollManager.isTriggered)
			}
		}
	) { innerPadding ->
		val value = author
		if (value == null) {
			return@Scaffold
		}

		val bio = remember(value.description) { htmlToPlainText(value.description) }
		val books = value.books

		ArtGrid(
			modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
			state = gridState,
			contentPadding = innerPadding.withoutTop() + PaddingValues(horizontal = 16.dp, vertical = 16.dp),
			verticalArrangement = Arrangement.spacedBy(16.dp)
		) {
			item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
				Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
					AuthorAvatar(name = value.name, imageUrl = value.imageUrl)
					Spacer(Modifier.height(10.dp))
					Text(
						text = value.name,
						style = MaterialTheme.typography.headlineSmall,
						fontWeight = FontWeight.SemiBold,
						textAlign = TextAlign.Center
					)
					Text(
						text = pluralStringResource(
							R.plurals.audiobook_books_count,
							books.size,
							books.size
						),
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)

					if (bio != null) {
						Spacer(Modifier.height(12.dp))
						Text(
							text = bio,
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
							maxLines = if (bioExpanded) Int.MAX_VALUE else 6,
							overflow = TextOverflow.Ellipsis
						)
						Text(
							text = stringResource(
								if (bioExpanded) {
									R.string.audiobook_show_less
								} else {
									R.string.audiobook_read_more
								}
							),
							style = MaterialTheme.typography.labelLarge,
							color = MaterialTheme.colorScheme.primary,
							modifier = Modifier
								.padding(top = 4.dp)
								.clickable { bioExpanded = !bioExpanded }
						)
					}
				}
			}

			items(books.size, key = { books[it].id }) { index ->
				val book = books[index]
				BookArtGridItem(book = book) {
					backStack.add(Screen.BookDetail(book.id))
				}
			}
		}
	}
}
