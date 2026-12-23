/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.repository

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.database.dao.AudiobookDao
import io.github.nizarcan.odea.database.dao.SongDao
import io.github.nizarcan.odea.database.mapper.toDomainAuthor
import io.github.nizarcan.odea.database.mapper.toDomainBook
import io.github.nizarcan.odea.database.mapper.toDomainSeries
import io.github.nizarcan.odea.database.mapper.toDomainSeriesRef
import io.github.nizarcan.odea.database.mapper.toDomainModel
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.audiobook.orderSeriesBooks
import io.github.nizarcan.odea.domain.manager.session.DownloadManager
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.audiobook.DomainAuthor
import io.github.nizarcan.odea.domain.model.audiobook.DomainBook
import io.github.nizarcan.odea.domain.model.audiobook.DomainSeries

class BookRepository(
	private val audiobookDao: AudiobookDao,
	private val albumDao: AlbumDao,
	private val songDao: SongDao,
	private val sessionManager: SessionManager,
	private val progressRepository: ProgressRepository,
	private val downloadManager: DownloadManager,
	accountSession: AccountSession
) : AutoCloseable {
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

	init {
		accountSession.track(this)
	}

	override fun close() {
		scope.cancel()
	}

	/**
	 * One entry per album. Series links are combined in a second flow so a book that belongs to
	 * several series is not duplicated in grids.
	 */
	val books: SharedFlow<List<DomainBook>> = combine(
		audiobookDao.getBooks(),
		audiobookDao.getAllBookSeries()
	) { rows, seriesLinks ->
		val seriesByAlbum = seriesLinks.groupBy { it.albumId }

		rows.map { row ->
			row.toDomainBook(
				series = seriesByAlbum[row.albumId].orEmpty().map { it.toDomainSeriesRef() }
			)
		}
	}
		.flowOn(Dispatchers.Default)
		.shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)

	fun book(albumId: String): Flow<DomainBook?> = combine(
		audiobookDao.observeBook(albumId),
		audiobookDao.observeBookSeries(albumId)
	) { row, seriesLinks ->
		row?.toDomainBook(series = seriesLinks.map { it.toDomainSeriesRef() })
	}
		.flowOn(Dispatchers.Default)
		.distinctUntilChanged()

	suspend fun album(albumId: String): DomainAlbum? =
		albumDao.getAlbumById(albumId)?.toDomainModel()

	suspend fun refreshProgress() {
		progressRepository.refreshFromServer()
	}

	suspend fun setFinished(book: DomainBook, finished: Boolean) {
		val server = sessionManager.audiobooks ?: return
		if (finished) {
			server.markFinished(book.id, book.duration)
		} else {
			server.markUnfinished(book.id, book.duration)
		}
		progressRepository.refreshFromServer()
	}

	suspend fun songIds(albumId: String): List<String> =
		songDao.getSongsByAlbumId(albumId).map { it.songId }

	suspend fun download(book: DomainBook) {
		downloadManager.downloadCollection(songIds(book.id))
	}

	suspend fun removeDownload(book: DomainBook) {
		downloadManager.deleteDownloadedCollection(songIds(book.id))
	}
}

class SeriesRepository(
	private val audiobookDao: AudiobookDao,
	private val bookRepository: BookRepository,
	accountSession: AccountSession
) : AutoCloseable {
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

	init {
		accountSession.track(this)
	}

	override fun close() {
		scope.cancel()
	}

	val series: SharedFlow<List<DomainSeries>> = combine(
		audiobookDao.getSeries(),
		bookRepository.books
	) { entities, books ->
		val booksBySeries = buildMap<String, MutableList<DomainBook>> {
			for (book in books) {
				for (seriesRef in book.series) {
					getOrPut(seriesRef.id) { mutableListOf() }.add(book)
				}
			}
		}

		entities.mapNotNull { entity ->
			val inSeries = booksBySeries[entity.seriesId].orEmpty().distinctBy { it.id }
			if (inSeries.isEmpty()) return@mapNotNull null

			entity.toDomainSeries(books = orderSeriesBooks(inSeries, entity.seriesId))
		}
	}
		.flowOn(Dispatchers.Default)
		.shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)

	fun series(seriesId: String): Flow<DomainSeries?> = series
		.map { list -> list.firstOrNull { it.id == seriesId } }
		.distinctUntilChanged()
}

class AuthorRepository(
	private val audiobookDao: AudiobookDao,
	private val bookRepository: BookRepository,
	accountSession: AccountSession
) : AutoCloseable {
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

	init {
		accountSession.track(this)
	}

	override fun close() {
		scope.cancel()
	}

	val authors: SharedFlow<List<DomainAuthor>> = combine(
		audiobookDao.getAuthors(),
		bookRepository.books
	) { entities, books ->
		val booksByAuthor = buildMap<String, MutableList<DomainBook>> {
			for (book in books) {
				for (author in book.authors) {
					getOrPut(author.id) { mutableListOf() }.add(book)
				}
			}
		}

		entities.mapNotNull { entity ->
			val authored = booksByAuthor[entity.artistId].orEmpty().distinctBy { it.id }
			if (authored.isEmpty()) return@mapNotNull null

			entity.toDomainAuthor(books = authored)
		}
	}
		.flowOn(Dispatchers.Default)
		.shareIn(scope, SharingStarted.WhileSubscribed(5_000), replay = 1)

	fun author(artistId: String): Flow<DomainAuthor?> = authors
		.map { list -> list.firstOrNull { it.id == artistId } }
		.distinctUntilChanged()
}

data class HomeShelf(
	val id: String,
	val label: String,
	val books: List<DomainBook>
)

class HomeRepository(
	private val audiobookDao: AudiobookDao,
	private val bookRepository: BookRepository,
	private val sessionManager: SessionManager
) {
	private var cachedShelves: List<HomeShelf>? = null

	fun cached(): List<HomeShelf>? = cachedShelves

	suspend fun shelves(force: Boolean = false): List<HomeShelf> {
		if (!force) cachedShelves?.let { return it }

		val server = sessionManager.audiobooks ?: return emptyList()
		val shelves = runCatching { server.getPersonalizedShelves() }
			.getOrDefault(emptyList())
			.filterNot { it.id == "continue-listening" }

		val requestedIds = shelves.flatMap { it.albumIds }.distinct()
		if (requestedIds.isEmpty()) {
			cachedShelves = emptyList()
			return emptyList()
		}

		val rows = requestedIds.chunked(500).flatMap { audiobookDao.getBooksByIds(it) }
		val seriesByAlbum = requestedIds.chunked(500)
			.flatMap { audiobookDao.getBookSeriesByAlbumIds(it) }
			.groupBy { it.albumId }

		val booksById = rows.associate { row ->
			row.albumId to row.toDomainBook(
				series = seriesByAlbum[row.albumId].orEmpty().map { it.toDomainSeriesRef() }
			)
		}

		val mapped = shelves.mapNotNull { shelf ->
			val books = shelf.albumIds.mapNotNull(booksById::get)
			if (books.isEmpty()) return@mapNotNull null
			HomeShelf(id = shelf.id, label = shelf.label, books = books)
		}

		cachedShelves = mapped
		return mapped
	}

	suspend fun search(query: String) = sessionManager.audiobooks?.searchAudiobooks(query)
}
