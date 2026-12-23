/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.audiobook

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import io.github.nizarcan.odea.domain.audiobook.orderSeriesBooks
import io.github.nizarcan.odea.domain.audiobook.progressPercent
import io.github.nizarcan.odea.domain.audiobook.remainingDuration
import io.github.nizarcan.odea.domain.manager.ui.ShareManager
import io.github.nizarcan.odea.domain.model.audiobook.DomainBook
import io.github.nizarcan.odea.domain.model.settings.BottomBarVisibilityMode
import io.github.nizarcan.odea.domain.repository.BookRepository
import io.github.nizarcan.odea.domain.repository.SeriesRepository
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.filled.Play
import io.github.nizarcan.odea.icons.outlined.Check
import io.github.nizarcan.odea.icons.outlined.Download
import io.github.nizarcan.odea.icons.outlined.DownloadOff
import io.github.nizarcan.odea.icons.outlined.MoreVert
import io.github.nizarcan.odea.icons.outlined.Share
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.ui.component.common.CoverArt
import io.github.nizarcan.odea.ui.component.layout.NestedTopBar
import io.github.nizarcan.odea.ui.component.layout.RootBottomBar
import io.github.nizarcan.odea.ui.component.layout.TopBarButton
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.audiobook.component.BookArtGridItem
import io.github.nizarcan.odea.ui.util.rememberColorSchemeFromCoverArt
import io.github.nizarcan.odea.ui.util.withoutTop
import kotlin.time.Duration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailScreen(albumId: String) {
	val bookRepository = koinInject<BookRepository>()
	val seriesRepository = koinInject<SeriesRepository>()
	val player = koinInject<PlayerRepository>()
	val shareManager = koinInject<ShareManager>()
	val preferenceManager = koinInject<PreferenceManager>()
	val sizeClass = LocalSizeClass.current
	val scrollManager = LocalBottomBarScrollManager.current
	val backStack = LocalNavStack.current
	val scope = rememberCoroutineScope()

	val bookState by remember(bookRepository, albumId) {
		bookRepository.book(albumId)
	}.collectAsStateWithLifecycle(initialValue = null)
	val book = bookState
	val books by bookRepository.books.collectAsStateWithLifecycle(initialValue = emptyList())
	val seriesList by seriesRepository.series.collectAsStateWithLifecycle(initialValue = emptyList())

	val listState = rememberLazyListState()
	val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
	var descriptionExpanded by rememberSaveable { mutableStateOf(false) }
	var moreExpanded by remember { mutableStateOf(false) }
	val preferBottomBar =
		preferenceManager.bottomBarVisibilityMode == BottomBarVisibilityMode.AllScreens

	val play: (DomainBook) -> Unit = { target ->
		scope.launch {
			bookRepository.album(target.id)?.let { player.playNow(it, resume = true) }
		}
	}

	Scaffold(
		topBar = {
			NestedTopBar(
				title = {
					if (scrolled && book != null) {
						Text(
							text = book.title,
							style = MaterialTheme.typography.titleMedium,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis
						)
					}
				},
				actions = {
					if (book != null) {
						Box {
							TopBarButton(onClick = { moreExpanded = true }) {
								Icon(
									imageVector = Icons.Outlined.MoreVert,
									contentDescription = stringResource(R.string.action_more)
								)
							}
							BookMoreMenu(
								expanded = moreExpanded,
								book = book,
								onDismiss = { moreExpanded = false },
								onToggleFinished = {
									scope.launch {
										bookRepository.setFinished(book, !book.isFinished)
									}
								},
								onToggleDownload = {
									scope.launch {
										if (book.isDownloaded) {
											bookRepository.removeDownload(book)
										} else {
											bookRepository.download(book)
										}
									}
								},
								onGoToAuthor = { authorId ->
									backStack.add(Screen.BookAuthorDetail(authorId))
								},
								onGoToSeries = { seriesId ->
									backStack.add(Screen.SeriesDetail(seriesId))
								}
							)
						}
					}
				}
			)
		},
		bottomBar = {
			if (sizeClass.widthSizeClass < WindowWidthSizeClass.Medium && preferBottomBar) {
				RootBottomBar(scrolled = scrollManager.isTriggered)
			}
		}
	) { innerPadding ->
		if (book == null) {
			Box(
				modifier = Modifier
					.padding(innerPadding)
					.padding(32.dp),
				contentAlignment = Alignment.Center
			) {
				Text(stringResource(R.string.audiobook_not_found))
			}
			return@Scaffold
		}

		val bookSeries = book.series
		val orderedSeriesBooks = remember(book.id, bookSeries, seriesList) {
			val filtered = bookSeries
				.flatMap { ref ->
					seriesList.firstOrNull { it.id == ref.id }?.books.orEmpty()
				}
				.distinctBy { it.id }
				.filter { it.id != book.id }
			orderSeriesBooks(filtered, bookSeries.firstOrNull()?.id)
		}
		val authorBooks = remember(book.id, book.authors, books) {
			val authorIds = book.authors.mapTo(HashSet()) { it.id }
			books.filter { candidate ->
				candidate.id != book.id && candidate.authors.firstOrNull()?.id in authorIds
			}
		}
		val description = remember(book.description) { htmlToPlainText(book.description) }

		LazyColumn(
			modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
			state = listState,
			contentPadding = innerPadding.withoutTop() + PaddingValues(bottom = 32.dp)
		) {
			item(key = "hero") {
				BookHero(book = book, onPlay = { play(book) })
			}

			item(key = "actions") {
				BookActions(
					book = book,
					onToggleDownload = {
						scope.launch {
							if (book.isDownloaded) {
								bookRepository.removeDownload(book)
							} else {
								bookRepository.download(book)
							}
						}
					},
					onToggleFinished = {
						scope.launch { bookRepository.setFinished(book, !book.isFinished) }
					},
					onShare = {
						shareManager.shareString("${book.title} — ${book.authors.joinToString { it.name }}")
					}
				)
			}

			if (description != null) {
				item(key = "description") {
					Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
						Text(
							text = stringResource(R.string.audiobook_about),
							style = MaterialTheme.typography.titleMedium,
							fontWeight = FontWeight.SemiBold
						)
						Spacer(Modifier.height(6.dp))
						Text(
							text = description,
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
							maxLines = if (descriptionExpanded) Int.MAX_VALUE else 5,
							overflow = TextOverflow.Ellipsis
						)
						Text(
							text = stringResource(
								if (descriptionExpanded) {
									R.string.audiobook_show_less
								} else {
									R.string.audiobook_read_more
								}
							),
							style = MaterialTheme.typography.labelLarge,
							color = MaterialTheme.colorScheme.primary,
							modifier = Modifier
								.padding(top = 4.dp)
								.clickable { descriptionExpanded = !descriptionExpanded }
						)
					}
				}
			}

			if (book.genres.isNotEmpty()) {
				item(key = "genres") {
					LazyRow(
						contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
						horizontalArrangement = Arrangement.spacedBy(8.dp)
					) {
						items(book.genres, key = { it }) { genre ->
							Surface(
								shape = CircleShape,
								color = MaterialTheme.colorScheme.surfaceContainerHigh
							) {
								Text(
									text = genre,
									style = MaterialTheme.typography.labelMedium,
									modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
								)
							}
						}
					}
				}
			}

			item(key = "details") {
				BookFacts(book = book)
			}

			if (orderedSeriesBooks.isNotEmpty()) {
				item(key = "series_header") {
					SectionHeader(stringResource(R.string.audiobook_more_in_series))
				}
				item(key = "series_row") {
					LazyRow(
						contentPadding = PaddingValues(horizontal = 20.dp),
						horizontalArrangement = Arrangement.spacedBy(12.dp)
					) {
						items(
							orderedSeriesBooks,
							key = { it.id }
						) { item ->
							BookArtGridItem(
								book = item,
								modifier = Modifier.width(132.dp)
							) {
								backStack.add(Screen.BookDetail(item.id))
							}
						}
					}
				}
			}

			if (authorBooks.isNotEmpty()) {
				val authorName = book.authors.firstOrNull()?.name.orEmpty()
				item(key = "author_header") {
					SectionHeader(stringResource(R.string.audiobook_more_by, authorName))
				}
				item(key = "author_row") {
					LazyRow(
						contentPadding = PaddingValues(horizontal = 20.dp),
						horizontalArrangement = Arrangement.spacedBy(12.dp)
					) {
						items(authorBooks, key = { it.id }) { item ->
							BookArtGridItem(
								book = item,
								modifier = Modifier.width(132.dp)
							) {
								backStack.add(Screen.BookDetail(item.id))
							}
						}
					}
				}
			}
		}
	}
}

@Composable
private fun BookHero(book: DomainBook, onPlay: () -> Unit) {
	val scheme = rememberColorSchemeFromCoverArt(book.coverArtId, forceDark = false)
	val progress = book.progress

	Column(
		modifier = Modifier
			.fillMaxWidth()
			.background(scheme.surfaceContainer)
			.padding(20.dp),
		horizontalAlignment = Alignment.CenterHorizontally
	) {
		CoverArt(
			modifier = Modifier
				.width(200.dp)
				.aspectRatio(1f)
				.clip(RoundedCornerShape(20.dp)),
			coverArtId = book.coverArtId,
			contentDescription = book.title
		)

		Spacer(Modifier.height(16.dp))
		Text(
			text = book.title,
			style = MaterialTheme.typography.headlineSmall,
			fontWeight = FontWeight.SemiBold,
			color = scheme.onSurface,
			textAlign = TextAlign.Center
		)
		book.subtitle?.let { subtitle ->
			Spacer(Modifier.height(4.dp))
			Text(
				text = subtitle,
				style = MaterialTheme.typography.bodyMedium,
				color = scheme.onSurfaceVariant,
				textAlign = TextAlign.Center
			)
		}
		Spacer(Modifier.height(8.dp))

		val authorNames = book.authors.joinToString { it.name }
		if (authorNames.isNotBlank()) {
			Text(
				text = authorNames,
				style = MaterialTheme.typography.bodyLarge,
				color = scheme.onSurfaceVariant
			)
		}
		if (book.narrators.isNotEmpty()) {
			Text(
				text = stringResource(R.string.audiobook_narrated_by, book.narrators.joinToString()),
				style = MaterialTheme.typography.bodySmall,
				color = scheme.onSurfaceVariant
			)
		}
		book.series.firstOrNull()?.let { series ->
			Spacer(Modifier.height(8.dp))
			Surface(
				shape = CircleShape,
				color = scheme.primaryContainer
			) {
				Text(
					text = series.sequence?.takeIf { it.isNotBlank() }?.let { "$it · ${series.name}" }
						?: series.name,
					style = MaterialTheme.typography.labelMedium,
					color = scheme.onPrimaryContainer,
					modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
				)
			}
		}

		Spacer(Modifier.height(16.dp))

		if (progress != null && !progress.isFinished) {
			LinearProgressIndicator(
				progress = { progressPercent(book) / 100f },
				modifier = Modifier
					.fillMaxWidth()
					.height(4.dp)
					.clip(RoundedCornerShape(2.dp)),
				color = scheme.primary,
				trackColor = scheme.primary.copy(alpha = 0.18f),
				drawStopIndicator = {}
			)
			Text(
				text = "${progressPercent(book)}% · ${
					stringResource(
						R.string.audiobook_time_left,
						formatTimeLeft(remainingDuration(book))
					)
				}",
				style = MaterialTheme.typography.labelMedium,
				color = scheme.onSurfaceVariant,
				modifier = Modifier.padding(top = 6.dp)
			)
			Spacer(Modifier.height(10.dp))
		}

		Button(
			onClick = onPlay,
			shape = CircleShape,
			modifier = Modifier.fillMaxWidth()
		) {
			Icon(
				imageVector = Icons.Filled.Play,
				contentDescription = null,
				modifier = Modifier.size(20.dp)
			)
			Spacer(Modifier.width(8.dp))
			Text(
				text = when {
					progress == null || progress.isFinished && progress.currentTime <= Duration.ZERO ->
						stringResource(R.string.audiobook_listen)

					progress.isFinished -> stringResource(R.string.audiobook_listen_again)
					else -> stringResource(R.string.audiobook_resume)
				}
			)
		}
	}
}

@Composable
private fun BookActions(
	book: DomainBook,
	onToggleDownload: () -> Unit,
	onToggleFinished: () -> Unit,
	onShare: () -> Unit
) {
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 20.dp, vertical = 12.dp),
		horizontalArrangement = Arrangement.spacedBy(8.dp)
	) {
		FilledTonalButton(onClick = onToggleDownload, modifier = Modifier.weight(1f)) {
			Icon(
				imageVector = if (book.isDownloaded) {
					Icons.Outlined.DownloadOff
				} else {
					Icons.Outlined.Download
				},
				contentDescription = null,
				modifier = Modifier.size(18.dp)
			)
			Spacer(Modifier.width(6.dp))
			Text(
				text = stringResource(
					if (book.isDownloaded) {
						R.string.audiobook_remove
					} else {
						R.string.action_download
					}
				),
				maxLines = 1,
				overflow = TextOverflow.Ellipsis
			)
		}
		FilledTonalButton(onClick = onToggleFinished, modifier = Modifier.weight(1f)) {
			Icon(
				imageVector = Icons.Outlined.Check,
				contentDescription = null,
				modifier = Modifier.size(18.dp)
			)
			Spacer(Modifier.width(6.dp))
			Text(
				text = stringResource(
					if (book.isFinished) {
						R.string.audiobook_unfinish
					} else {
						R.string.audiobook_finish
					}
				),
				maxLines = 1,
				overflow = TextOverflow.Ellipsis
			)
		}
		TopBarButton(onClick = onShare) {
			Icon(
				imageVector = Icons.Outlined.Share,
				contentDescription = stringResource(R.string.action_share)
			)
		}
	}
}

@Composable
private fun BookFacts(book: DomainBook) {
	Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
		Text(
			text = stringResource(R.string.audiobook_details),
			style = MaterialTheme.typography.titleMedium,
			fontWeight = FontWeight.SemiBold
		)
		Spacer(Modifier.height(6.dp))

		FactRow(
			label = stringResource(R.string.audiobook_author),
			value = book.authors.joinToString { it.name }.ifBlank { null }
		)
		FactRow(
			label = stringResource(R.string.audiobook_narrator),
			value = book.narrators.joinToString().ifBlank { null }
		)
		book.series.forEach { series ->
			FactRow(
				label = stringResource(R.string.audiobook_series),
				value = series.sequence?.takeIf { it.isNotBlank() }?.let { "$it · ${series.name}" }
					?: series.name
			)
		}
		FactRow(
			label = stringResource(R.string.audiobook_duration),
			value = formatTimeLeft(book.duration)
		)
		FactRow(
			label = stringResource(R.string.audiobook_year),
			value = book.year?.toString()
		)
		FactRow(
			label = stringResource(R.string.audiobook_publisher),
			value = book.publisher
		)
		FactRow(
			label = stringResource(R.string.audiobook_language),
			value = book.language
		)
		FactRow(
			label = stringResource(R.string.audiobook_isbn),
			value = book.isbn
		)
		if (book.chapterCount > 0) {
			FactRow(
				label = stringResource(R.string.audiobook_chapters_label),
				value = book.chapterCount.toString()
			)
		}
	}
}

@Composable
private fun FactRow(label: String, value: String?) {
	if (value.isNullOrBlank()) return

	Row(modifier = Modifier.padding(vertical = 3.dp)) {
		Text(
			text = label,
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			modifier = Modifier.width(110.dp)
		)
		Text(
			text = value,
			style = MaterialTheme.typography.bodyMedium
		)
	}
}

@Composable
private fun SectionHeader(title: String) {
	Text(
		text = title,
		style = MaterialTheme.typography.titleMedium,
		fontWeight = FontWeight.SemiBold,
		modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp)
	)
}

@Composable
private fun BookMoreMenu(
	expanded: Boolean,
	book: DomainBook,
	onDismiss: () -> Unit,
	onToggleFinished: () -> Unit,
	onToggleDownload: () -> Unit,
	onGoToAuthor: (String) -> Unit,
	onGoToSeries: (String) -> Unit
) {
	DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
		DropdownMenuItem(
			text = {
				Text(
					stringResource(
						if (book.isFinished) {
							R.string.audiobook_unfinish
						} else {
							R.string.audiobook_finish
						}
					)
				)
			},
			onClick = {
				onToggleFinished()
				onDismiss()
			}
		)
		DropdownMenuItem(
			text = {
				Text(
					stringResource(
						if (book.isDownloaded) {
							R.string.audiobook_remove_download
						} else {
							R.string.action_download
						}
					)
				)
			},
			onClick = {
				onToggleDownload()
				onDismiss()
			}
		)
		book.authors.firstOrNull()?.let { author ->
			DropdownMenuItem(
				text = { Text(stringResource(R.string.audiobook_go_to_author)) },
				onClick = {
					onGoToAuthor(author.id)
					onDismiss()
				}
			)
		}
		book.series.forEach { series ->
			DropdownMenuItem(
				text = { Text(stringResource(R.string.audiobook_go_to_series)) },
				onClick = {
					onGoToSeries(series.id)
					onDismiss()
				}
			)
		}
	}
}
