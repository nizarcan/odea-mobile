/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.audiobook

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalBottomBarScrollManager
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.di.LocalSizeClass
import io.github.nizarcan.odea.domain.model.audiobook.DomainAudiobookSearchResult
import io.github.nizarcan.odea.domain.model.settings.BottomBarVisibilityMode
import io.github.nizarcan.odea.domain.repository.AuthorRepository
import io.github.nizarcan.odea.domain.repository.BookRepository
import io.github.nizarcan.odea.domain.repository.HomeRepository
import io.github.nizarcan.odea.domain.repository.SeriesRepository
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.ui.component.common.CoverArt
import io.github.nizarcan.odea.ui.component.common.Monogram
import io.github.nizarcan.odea.ui.component.layout.RootBottomBar
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.search.component.SearchScreenTopBar
import io.github.nizarcan.odea.ui.util.withoutTop

@Composable
fun AudiobookSearchScreen() {
	val bookRepository = koinInject<BookRepository>()
	val authorRepository = koinInject<AuthorRepository>()
	val seriesRepository = koinInject<SeriesRepository>()
	val homeRepository = koinInject<HomeRepository>()
	val preferenceManager = koinInject<PreferenceManager>()
	val sizeClass = LocalSizeClass.current
	val scrollManager = LocalBottomBarScrollManager.current
	val backStack = LocalNavStack.current

	val books by bookRepository.books.collectAsStateWithLifecycle(initialValue = emptyList())
	val authors by authorRepository.authors.collectAsStateWithLifecycle(initialValue = emptyList())
	val series by seriesRepository.series.collectAsStateWithLifecycle(initialValue = emptyList())

	val query = rememberSaveable(saver = TextFieldState.Saver) { TextFieldState() }
	var debouncedQuery by remember { mutableStateOf("") }
	var narratorFilter by rememberSaveable { mutableStateOf<String?>(null) }
	var result by remember { mutableStateOf<DomainAudiobookSearchResult?>(null) }

	LaunchedEffect(Unit) {
		snapshotFlow { query.text.toString().trim() }
			.distinctUntilChanged()
			.collectLatest { text ->
				if (text.length < 2) {
					debouncedQuery = ""
					result = null
					narratorFilter = null
					return@collectLatest
				}
				delay(150)
				debouncedQuery = text
				delay(150)
				result = homeRepository.search(text)
			}
	}

	val booksById = remember(books) { books.associateBy { it.id } }
	val allNarrators = remember(books) { books.flatMap { it.narrators }.distinct() }

	val searchableBooks = remember(books, debouncedQuery) {
		if (debouncedQuery.length < 2) emptyList()
		else books.filter { book ->
			book.title.contains(debouncedQuery, ignoreCase = true) ||
				book.authors.any { it.name.contains(debouncedQuery, ignoreCase = true) }
		}
	}
	val resultBooks = remember(result, booksById, searchableBooks) {
		result?.albumIds.orEmpty()
			.mapNotNull(booksById::get)
			.ifEmpty { searchableBooks }
	}
	val shownBooks = remember(resultBooks, narratorFilter) {
		narratorFilter?.let { narrator ->
			resultBooks.filter { book -> book.narrators.any { it.equals(narrator, ignoreCase = true) } }
		} ?: resultBooks
	}
	val shownAuthors = remember(authors, debouncedQuery) {
		if (debouncedQuery.length < 2) emptyList()
		else authors.filter { it.name.contains(debouncedQuery, ignoreCase = true) }
	}
	val shownSeries = remember(series, debouncedQuery) {
		if (debouncedQuery.length < 2) emptyList()
		else series.filter { it.name.contains(debouncedQuery, ignoreCase = true) }
	}
	val shownNarrators = remember(allNarrators, debouncedQuery) {
		if (debouncedQuery.length < 2) emptyList()
		else allNarrators.filter { it.contains(debouncedQuery, ignoreCase = true) }
	}

	val preferBottomBar =
		preferenceManager.bottomBarVisibilityMode == BottomBarVisibilityMode.AllScreens

	Scaffold(
		topBar = {
			Column(
				modifier = Modifier
					.background(MaterialTheme.colorScheme.surface)
					.padding(TopAppBarDefaults.windowInsets.asPaddingValues())
			) {
				SearchScreenTopBar(
					query = query,
					nested = true,
					onSearch = { }
				)
			}
		},
		bottomBar = {
			if (sizeClass.widthSizeClass < WindowWidthSizeClass.Medium && preferBottomBar) {
				RootBottomBar(scrolled = scrollManager.isTriggered)
			}
		}
	) { innerPadding ->
		LazyColumn(
			modifier = Modifier
				.fillMaxSize()
				.padding(top = innerPadding.calculateTopPadding()),
			contentPadding = innerPadding.withoutTop() + PaddingValues(bottom = 24.dp)
		) {
			if (shownNarrators.isNotEmpty()) {
				item(key = "narrators_header") { SearchHeader(stringResource(R.string.audiobook_narrator)) }
				item(key = "narrators") {
					LazyRow(
						contentPadding = PaddingValues(horizontal = 16.dp),
						horizontalArrangement = Arrangement.spacedBy(8.dp)
					) {
						items(shownNarrators, key = { it }) { narrator ->
							FilterChip(
								selected = narratorFilter == narrator,
								onClick = {
									narratorFilter = if (narratorFilter == narrator) null else narrator
								},
								label = { Text(narrator) }
							)
						}
					}
				}
			}

			if (shownAuthors.isNotEmpty()) {
				item(key = "authors_header") { SearchHeader(stringResource(R.string.title_authors)) }
				items(shownAuthors, key = { "author_${it.id}" }) { author ->
					SearchRow(
						title = author.name,
						subtitle = pluralStringResource(
							R.plurals.audiobook_books_count,
							author.books.size,
							author.books.size
						),
						coverArtId = author.imageUrl,
						monogramText = author.name,
						circle = true
					) {
						backStack.add(Screen.BookAuthorDetail(author.id))
					}
				}
			}

			if (shownSeries.isNotEmpty()) {
				item(key = "series_header") { SearchHeader(stringResource(R.string.title_series)) }
				items(shownSeries, key = { "series_${it.id}" }) { item ->
					SearchRow(
						title = item.name,
						subtitle = pluralStringResource(
							R.plurals.audiobook_books_count,
							item.books.size,
							item.books.size
						),
						coverArtId = item.books.firstOrNull()?.coverArtId,
						monogramText = item.name,
						circle = false
					) {
						backStack.add(Screen.SeriesDetail(item.id))
					}
				}
			}

			if (shownBooks.isNotEmpty()) {
				item(key = "books_header") { SearchHeader(stringResource(R.string.title_books)) }
				items(shownBooks, key = { "book_${it.id}" }) { book ->
					SearchRow(
						title = book.title,
						subtitle = book.authors.firstOrNull()?.name,
						coverArtId = book.coverArtId,
						monogramText = book.title,
						circle = false
					) {
						backStack.add(Screen.BookDetail(book.id))
					}
				}
			}

			if (query.text.length >= 2 && shownBooks.isEmpty() &&
				shownAuthors.isEmpty() && shownSeries.isEmpty() && shownNarrators.isEmpty()
			) {
				item(key = "no_results") {
					Text(
						text = stringResource(R.string.audiobook_no_results),
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
						modifier = Modifier.padding(24.dp)
					)
				}
			}
		}
	}
}

@Composable
private fun SearchHeader(title: String) {
	Text(
		text = title,
		style = MaterialTheme.typography.titleMedium,
		fontWeight = FontWeight.SemiBold,
		modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp)
	)
}

@Composable
private fun SearchRow(
	title: String,
	subtitle: String?,
	coverArtId: String?,
	monogramText: String,
	circle: Boolean,
	onClick: () -> Unit
) {
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.clickable(onClick = onClick)
			.padding(horizontal = 20.dp, vertical = 8.dp),
		horizontalArrangement = Arrangement.spacedBy(12.dp),
		verticalAlignment = Alignment.CenterVertically
	) {
		if (coverArtId != null) {
			CoverArt(
				modifier = Modifier
					.size(48.dp)
					.clip(if (circle) CircleShape else RoundedCornerShape(8.dp)),
				coverArtId = coverArtId,
				contentDescription = title,
				contentScale = androidx.compose.ui.layout.ContentScale.Crop,
				shape = if (circle) CircleShape else RoundedCornerShape(8.dp)
			)
		} else {
			Monogram(text = monogramText, size = 48.dp)
		}
		Column(modifier = Modifier.weight(1f)) {
			Text(
				text = title,
				style = MaterialTheme.typography.bodyLarge,
				fontWeight = FontWeight.SemiBold,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis
			)
			subtitle?.takeIf { it.isNotBlank() }?.let {
				Text(
					text = it,
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis
				)
			}
		}
	}
}
