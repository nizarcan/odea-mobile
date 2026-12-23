/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.audiobook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalBottomBarScrollManager
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.domain.audiobook.BookFilter
import io.github.nizarcan.odea.domain.audiobook.BookSort
import io.github.nizarcan.odea.domain.audiobook.filterBooks
import io.github.nizarcan.odea.domain.audiobook.sortBooks
import io.github.nizarcan.odea.domain.model.audiobook.DomainAuthor
import io.github.nizarcan.odea.domain.model.audiobook.DomainBook
import io.github.nizarcan.odea.domain.model.audiobook.DomainSeries
import io.github.nizarcan.odea.domain.repository.AuthorRepository
import io.github.nizarcan.odea.domain.repository.BookRepository
import io.github.nizarcan.odea.domain.repository.SeriesRepository
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.outlined.Sort
import io.github.nizarcan.odea.ui.component.layout.ArtGrid
import io.github.nizarcan.odea.ui.component.layout.artGridPlaceholder
import io.github.nizarcan.odea.ui.component.layout.RootBottomBar
import io.github.nizarcan.odea.ui.component.layout.RootTopBar
import io.github.nizarcan.odea.ui.component.layout.TopBarButton
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.audiobook.component.AuthorArtGridItem
import io.github.nizarcan.odea.ui.screen.audiobook.component.BookArtGridItem
import io.github.nizarcan.odea.ui.screen.audiobook.component.SeriesArtGridItem
import io.github.nizarcan.odea.ui.util.withoutTop
import io.github.nizarcan.odea.ui.viewmodel.RootViewModel

private enum class LibraryTab(val label: Int) {
	Books(R.string.title_books),
	Series(R.string.title_series),
	Authors(R.string.title_authors)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudiobookLibraryScreen() {
	val bookRepository = koinInject<BookRepository>()
	val seriesRepository = koinInject<SeriesRepository>()
	val authorRepository = koinInject<AuthorRepository>()
	val backStack = LocalNavStack.current
	val scrollManager = LocalBottomBarScrollManager.current
	val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
	val rootViewModel = koinViewModel<RootViewModel>()

	val booksState by bookRepository.books.collectAsStateWithLifecycle(initialValue = null)
	val books = booksState.orEmpty()
	val series by seriesRepository.series.collectAsStateWithLifecycle(initialValue = emptyList())
	val authors by authorRepository.authors.collectAsStateWithLifecycle(initialValue = emptyList())

	var tabIndex by rememberSaveable { mutableStateOf(LibraryTab.Books.ordinal) }
	var filter by rememberSaveable { mutableStateOf(BookFilter.All) }
	var sort by rememberSaveable { mutableStateOf(BookSort.Title) }

	val booksGridState = rememberLazyGridState()
	val seriesGridState = rememberLazyGridState()
	val authorsGridState = rememberLazyGridState()

	LaunchedEffect(Unit) {
		rootViewModel.events.collect { event ->
			if (event is RootViewModel.Event.ScrollToTop) {
				val state = when (LibraryTab.entries[tabIndex]) {
					LibraryTab.Books -> booksGridState
					LibraryTab.Series -> seriesGridState
					LibraryTab.Authors -> authorsGridState
				}
				state.animateScrollToItem(0)
			}
		}
	}

	val openBook: (DomainBook) -> Unit = { backStack.add(Screen.BookDetail(it.id)) }

	Scaffold(
		modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
		topBar = {
			RootTopBar({ Text(stringResource(R.string.title_library)) }, scrollBehavior) {
				if (LibraryTab.entries[tabIndex] == LibraryTab.Books) {
					SortMenu(sort = sort, onSort = { sort = it })
				}
			}
		},
		bottomBar = { RootBottomBar(scrolled = scrollManager.isTriggered) }
	) { innerPadding ->
		Column(
			modifier = Modifier
				.fillMaxSize()
				.padding(top = innerPadding.calculateTopPadding())
		) {
			val tabs = LibraryTab.entries
			PrimaryTabRow(selectedTabIndex = tabIndex) {
				tabs.forEachIndexed { index, tab ->
					Tab(
						selected = tabIndex == index,
						onClick = { tabIndex = index },
						text = {
							Text(
								text = stringResource(tab.label),
								fontWeight = if (tabIndex == index) {
									FontWeight.SemiBold
								} else {
									FontWeight.Normal
								}
							)
						}
					)
				}
			}

			if (booksState == null) {
				ArtGrid(
					modifier = Modifier.weight(1f),
					state = booksGridState,
					contentPadding = PaddingValues()
				) {
					artGridPlaceholder()
				}
				return@Column
			}

			when (tabs[tabIndex]) {
				LibraryTab.Books -> {
					val visibleBooks = remember(books, filter, sort) {
						sortBooks(filterBooks(books, filter), sort)
					}
					BooksGrid(
						modifier = Modifier.weight(1f),
						gridState = booksGridState,
						contentPadding = innerPadding.withoutTop(),
						books = visibleBooks,
						filter = filter,
						onFilter = { filter = it },
						onBookClick = openBook
					)
				}

				LibraryTab.Series -> SeriesGrid(
					modifier = Modifier.weight(1f),
					gridState = seriesGridState,
					contentPadding = innerPadding.withoutTop(),
					series = series,
					onSeriesClick = { backStack.add(Screen.SeriesDetail(it.id)) }
				)

				LibraryTab.Authors -> AuthorsGrid(
					modifier = Modifier.weight(1f),
					gridState = authorsGridState,
					contentPadding = innerPadding.withoutTop(),
					authors = authors,
					onAuthorClick = { backStack.add(Screen.BookAuthorDetail(it.id)) }
				)
			}
		}
	}
}

@Composable
private fun SortMenu(sort: BookSort, onSort: (BookSort) -> Unit) {
	var expanded by remember { mutableStateOf(false) }

	Box {
		TopBarButton(onClick = { expanded = true }) {
			Icon(
				imageVector = Icons.Outlined.Sort,
				contentDescription = stringResource(R.string.audiobook_sort_by)
			)
		}
		DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
			BookSort.entries.forEach { option ->
				DropdownMenuItem(
					text = { Text(stringResource(option.label())) },
					onClick = {
						onSort(option)
						expanded = false
					}
				)
			}
		}
	}
}

@Composable
fun BookSort.label() = when (this) {
	BookSort.Title -> R.string.audiobook_sort_title
	BookSort.Author -> R.string.audiobook_sort_author
	BookSort.RecentlyAdded -> R.string.audiobook_sort_recently_added
	BookSort.RecentlyListened -> R.string.audiobook_sort_recently_listened
	BookSort.Duration -> R.string.audiobook_sort_duration
	BookSort.Year -> R.string.audiobook_sort_year
}

@Composable
fun BookFilter.label() = when (this) {
	BookFilter.All -> R.string.audiobook_filter_all
	BookFilter.InProgress -> R.string.audiobook_filter_in_progress
	BookFilter.NotStarted -> R.string.audiobook_filter_not_started
	BookFilter.Finished -> R.string.audiobook_filter_finished
	BookFilter.Downloaded -> R.string.audiobook_filter_downloaded
}

@Composable
private fun BooksGrid(
	modifier: Modifier = Modifier,
	gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
	contentPadding: PaddingValues,
	books: List<DomainBook>,
	filter: BookFilter,
	onFilter: (BookFilter) -> Unit,
	onBookClick: (DomainBook) -> Unit
) {
	ArtGrid(
		modifier = modifier,
		state = gridState,
		contentPadding = contentPadding + PaddingValues(bottom = 24.dp),
		verticalArrangement = Arrangement.spacedBy(16.dp)
	) {
		item(span = { GridItemSpan(maxLineSpan) }) {
			LazyRow(
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
			) {
				items(BookFilter.entries, key = { it.name }) { option ->
					FilterChip(
						selected = filter == option,
						onClick = { onFilter(option) },
						label = { Text(stringResource(option.label())) }
					)
				}
			}
		}

		items(books.size, key = { books[it].id }) { index ->
			val book = books[index]
			BookArtGridItem(book = book) { onBookClick(book) }
		}

		if (books.isEmpty()) {
			item(span = { GridItemSpan(maxLineSpan) }) {
				Text(
					text = stringResource(R.string.audiobook_no_results),
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					modifier = Modifier.padding(vertical = 24.dp)
				)
			}
		}
	}
}

@Composable
private fun SeriesGrid(
	modifier: Modifier = Modifier,
	gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
	contentPadding: PaddingValues,
	series: List<DomainSeries>,
	onSeriesClick: (DomainSeries) -> Unit
) {
	ArtGrid(
		modifier = modifier,
		state = gridState,
		contentPadding = contentPadding + PaddingValues(bottom = 24.dp),
		verticalArrangement = Arrangement.spacedBy(16.dp)
	) {
		items(series.size, key = { series[it].id }) { index ->
			val item = series[index]
			SeriesArtGridItem(
				name = item.name,
				coverArtId = item.books.firstOrNull()?.coverArtId,
				started = item.books.count { it.progress != null },
				total = item.books.size,
				onClick = dropUnlessResumed { onSeriesClick(item) }
			)
		}
	}
}

@Composable
private fun AuthorsGrid(
	modifier: Modifier = Modifier,
	gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
	contentPadding: PaddingValues,
	authors: List<DomainAuthor>,
	onAuthorClick: (DomainAuthor) -> Unit
) {
	ArtGrid(
		modifier = modifier,
		state = gridState,
		contentPadding = contentPadding + PaddingValues(bottom = 24.dp),
		verticalArrangement = Arrangement.spacedBy(16.dp)
	) {
		items(authors.size, key = { authors[it].id }) { index ->
			val author = authors[index]
			AuthorArtGridItem(
				author = author,
				onClick = dropUnlessResumed { onAuthorClick(author) }
			)
		}
	}
}
