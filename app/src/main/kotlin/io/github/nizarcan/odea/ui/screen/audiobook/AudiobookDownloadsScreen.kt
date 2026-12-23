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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalBottomBarScrollManager
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.domain.manager.session.DownloadManager
import io.github.nizarcan.odea.domain.model.settings.DownloadDeletionType
import io.github.nizarcan.odea.domain.repository.BookRepository
import io.github.nizarcan.odea.ui.component.dialog.DeleteDownloadTarget
import io.github.nizarcan.odea.ui.component.dialog.rememberDownloadDeletionHandler
import io.github.nizarcan.odea.ui.component.layout.ArtGrid
import io.github.nizarcan.odea.ui.component.layout.artGridPlaceholder
import io.github.nizarcan.odea.ui.component.layout.RootBottomBar
import io.github.nizarcan.odea.ui.component.layout.RootTopBar
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.audiobook.component.BookArtGridItem
import io.github.nizarcan.odea.ui.util.withoutTop
import io.github.nizarcan.odea.ui.viewmodel.RootViewModel
import io.github.nizarcan.odea.util.toFileSize

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudiobookDownloadsScreen() {
	val bookRepository = koinInject<BookRepository>()
	val downloadManager = koinInject<DownloadManager>()
	val backStack = LocalNavStack.current
	val scope = rememberCoroutineScope()
	val scrollManager = LocalBottomBarScrollManager.current
	val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
	val gridState = rememberLazyGridState()
	val rootViewModel = koinViewModel<RootViewModel>()
	val deletionHandler = rememberDownloadDeletionHandler()

	val booksState by bookRepository.books.collectAsStateWithLifecycle(initialValue = null)
	val books = booksState.orEmpty()
	val downloadSize by downloadManager.downloadSize.collectAsStateWithLifecycle(initialValue = 0L)
	val downloaded = remember(books) { books.filter { it.isDownloaded } }

	LaunchedEffect(Unit) {
		rootViewModel.events.collect { event ->
			if (event is RootViewModel.Event.ScrollToTop) {
				gridState.animateScrollToItem(0)
			}
		}
	}

	Scaffold(
		modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
		topBar = {
			RootTopBar({ Text(stringResource(R.string.title_downloads)) }, scrollBehavior)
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

		if (downloaded.isEmpty()) {
			Box(
				modifier = Modifier
					.fillMaxSize()
					.padding(innerPadding),
				contentAlignment = Alignment.Center
			) {
				Column(horizontalAlignment = Alignment.CenterHorizontally) {
					Text(
						text = stringResource(R.string.audiobook_empty_downloads),
						style = MaterialTheme.typography.titleMedium,
						textAlign = TextAlign.Center
					)
					Spacer(Modifier.height(6.dp))
					Text(
						text = stringResource(
							R.string.audiobook_storage_used,
							downloadSize.toFileSize()
						),
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				}
			}
			return@Scaffold
		}

		ArtGrid(
			modifier = Modifier
				.fillMaxSize()
				.padding(top = innerPadding.calculateTopPadding()),
			state = gridState,
			contentPadding = innerPadding.withoutTop(),
			verticalArrangement = Arrangement.spacedBy(16.dp)
		) {
			item(span = { GridItemSpan(maxLineSpan) }, key = "storage", contentType = "header") {
				Text(
					text = stringResource(
						R.string.audiobook_storage_used,
						downloadSize.toFileSize()
					),
					style = MaterialTheme.typography.labelLarge,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}

			items(
				count = downloaded.size,
				key = { downloaded[it].id },
				contentType = { "book" }
			) { index ->
				val book = downloaded[index]
				BookArtGridItem(
					book = book,
					subtitle = listOfNotNull(
						book.authors.firstOrNull()?.name,
						book.downloadedBytes.toFileSize()
					).joinToString(" · "),
					onClick = { backStack.add(Screen.BookDetail(book.id)) },
					onLongClick = {
						scope.launch {
							deletionHandler.requestDelete(
								DeleteDownloadTarget.Collection(
									name = book.title,
									songIds = bookRepository.songIds(book.id),
									type = DownloadDeletionType.ALBUM
								)
							)
						}
					}
				)
			}
		}
	}
}
