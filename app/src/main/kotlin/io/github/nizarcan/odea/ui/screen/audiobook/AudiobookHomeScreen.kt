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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalBottomBarScrollManager
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.domain.audiobook.formatTimeLeft
import io.github.nizarcan.odea.domain.audiobook.progressPercent
import io.github.nizarcan.odea.domain.audiobook.remainingDuration
import io.github.nizarcan.odea.domain.model.audiobook.DomainBook
import io.github.nizarcan.odea.domain.playback.chapterIndexAt
import io.github.nizarcan.odea.domain.repository.BookRepository
import io.github.nizarcan.odea.domain.repository.HomeRepository
import io.github.nizarcan.odea.domain.repository.HomeShelf
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.filled.Play
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.ui.component.common.CoverArt
import io.github.nizarcan.odea.ui.component.layout.ArtGrid
import io.github.nizarcan.odea.ui.component.layout.artGridPlaceholder
import io.github.nizarcan.odea.ui.component.layout.RootBottomBar
import io.github.nizarcan.odea.ui.component.layout.RootTopBar
import io.github.nizarcan.odea.ui.component.layout.horizontalSection
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.audiobook.component.BookArtGridItem
import io.github.nizarcan.odea.ui.util.rememberColorSchemeFromCoverArt
import io.github.nizarcan.odea.ui.util.withoutTop
import io.github.nizarcan.odea.ui.viewmodel.RootViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudiobookHomeScreen() {
	val bookRepository = koinInject<BookRepository>()
	val homeRepository = koinInject<HomeRepository>()
	val player = koinInject<PlayerRepository>()
	val backStack = LocalNavStack.current
	val scope = rememberCoroutineScope()
	val scrollManager = LocalBottomBarScrollManager.current
	val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
	val gridState = rememberLazyGridState()
	val rootViewModel = koinViewModel<RootViewModel>()

	val booksState by bookRepository.books.collectAsStateWithLifecycle(initialValue = null)
	val books = booksState.orEmpty()
	var shelves by remember { mutableStateOf(homeRepository.cached().orEmpty()) }

	LaunchedEffect(Unit) {
		bookRepository.refreshProgress()
		shelves = homeRepository.shelves()
	}

	LaunchedEffect(Unit) {
		rootViewModel.events.collect { event ->
			if (event is RootViewModel.Event.ScrollToTop) {
				gridState.animateScrollToItem(0)
			}
		}
	}

	val play: (DomainBook) -> Unit = { book ->
		scope.launch {
			bookRepository.album(book.id)?.let { album ->
				player.playNow(album, resume = true)
			}
		}
	}

	val inProgress = remember(books) {
		books
			.filter { it.hasProgress }
			.sortedByDescending { it.progress?.lastUpdate }
	}
	val hero = remember(books, inProgress) {
		inProgress.firstOrNull()
			?: books.filter { it.progress == null }.maxByOrNull { it.addedAt }
	}
	val alsoInProgress = remember(inProgress) { inProgress.drop(1) }
	val alsoInProgressTitle = stringResource(R.string.audiobook_also_in_progress)

	Scaffold(
		modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
		topBar = {
			RootTopBar({ Text(stringResource(R.string.title_home)) }, scrollBehavior)
		},
		bottomBar = { RootBottomBar(scrolled = scrollManager.isTriggered) }
	) { innerPadding ->
		if (booksState == null) {
			ArtGrid(
				modifier = Modifier
					.fillMaxSize()
					.padding(innerPadding),
				state = gridState,
				contentPadding = PaddingValues()
			) {
				artGridPlaceholder()
			}
			return@Scaffold
		}

		if (books.isEmpty()) {
			EmptyHome(modifier = Modifier.padding(innerPadding))
			return@Scaffold
		}

		ArtGrid(
			modifier = Modifier
				.fillMaxSize()
				.padding(top = innerPadding.calculateTopPadding()),
			state = gridState,
			contentPadding = innerPadding.withoutTop()
		) {
			hero?.let { book ->
				item(key = "hero", contentType = "hero", span = { GridItemSpan(maxLineSpan) }) {
					HeroCard(
						book = book,
						modifier = Modifier.padding(vertical = 8.dp),
						onPlay = { play(book) },
						onOpen = { backStack.add(Screen.BookDetail(book.id)) }
					)
				}
			}

			horizontalSection(title = alsoInProgressTitle, state = alsoInProgress) { book ->
				BookArtGridItem(
					book = book,
					modifier = Modifier.width(150.dp),
					onClick = { backStack.add(Screen.BookDetail(book.id)) }
				)
			}

			shelves.forEach { shelf: HomeShelf ->
				horizontalSection(title = shelf.label, state = shelf.books) { book ->
					BookArtGridItem(
						book = book,
						modifier = Modifier.width(150.dp),
						onClick = { backStack.add(Screen.BookDetail(book.id)) }
					)
				}
			}
		}
	}
}

@Composable
private fun HeroCard(
	book: DomainBook,
	modifier: Modifier = Modifier,
	onPlay: () -> Unit,
	onOpen: () -> Unit
) {
	val scheme = rememberColorSchemeFromCoverArt(book.coverArtId, forceDark = false)
	val chapter = book.progress?.let { progress ->
		book.chapters.getOrNull(chapterIndexAt(book.chapters, progress.currentTime))
	}
	val progress = book.progress

	MaterialTheme(colorScheme = scheme) {
		Card(
			modifier = modifier.fillMaxWidth(),
			shape = RoundedCornerShape(28.dp),
			colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
		) {
			Row(
				modifier = Modifier.padding(16.dp),
				horizontalArrangement = Arrangement.spacedBy(16.dp)
			) {
				CoverArt(
					modifier = Modifier
						.size(112.dp)
						.clip(RoundedCornerShape(16.dp))
						.clickable(onClick = onOpen),
					coverArtId = book.coverArtId,
					contentDescription = book.title
				)
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = book.title,
						style = MaterialTheme.typography.titleLarge,
						fontWeight = FontWeight.SemiBold,
						color = MaterialTheme.colorScheme.onPrimaryContainer,
						maxLines = 3,
						overflow = TextOverflow.Ellipsis
					)
					val subtitle = chapter?.title ?: book.authors.firstOrNull()?.name
					if (!subtitle.isNullOrBlank()) {
						Text(
							text = subtitle,
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
							maxLines = 1,
							overflow = TextOverflow.Ellipsis
						)
					}

					Spacer(Modifier.height(10.dp))
					if (progress != null && !progress.isFinished) {
						LinearProgressIndicator(
							progress = { progressPercent(book) / 100f },
							modifier = Modifier
								.fillMaxWidth()
								.clip(RoundedCornerShape(3.dp)),
							color = MaterialTheme.colorScheme.primary,
							trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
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
							color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
						)
					}

					Spacer(Modifier.height(10.dp))
					Button(
						onClick = if (progress != null && !progress.isFinished) onPlay else onOpen,
						shape = RoundedCornerShape(50)
					) {
						if (progress != null && !progress.isFinished) {
							Icon(
								imageVector = Icons.Filled.Play,
								contentDescription = null,
								modifier = Modifier.size(18.dp)
							)
							Spacer(Modifier.width(6.dp))
						}
						Text(
							text = when {
								progress == null -> stringResource(R.string.audiobook_listen)
								progress.isFinished -> stringResource(R.string.audiobook_listen_again)
								else -> stringResource(R.string.audiobook_resume)
							}
						)
					}
				}
			}
		}
	}
}

@Composable
private fun EmptyHome(modifier: Modifier = Modifier) {
	Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(32.dp),
			horizontalAlignment = Alignment.CenterHorizontally
		) {
			Text(
				text = stringResource(R.string.audiobook_empty_home_title),
				style = MaterialTheme.typography.titleLarge,
				textAlign = TextAlign.Center
			)
			Spacer(Modifier.height(8.dp))
			Text(
				text = stringResource(R.string.audiobook_empty_home_subtitle),
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				textAlign = TextAlign.Center
			)
		}
	}
}
