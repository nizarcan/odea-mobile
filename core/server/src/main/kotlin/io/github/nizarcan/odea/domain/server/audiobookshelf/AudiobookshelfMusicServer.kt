/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf

import io.ktor.client.engine.HttpClientEngine
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainBookProgress
import io.github.nizarcan.odea.domain.model.DomainAlbumInfo
import io.github.nizarcan.odea.domain.model.DomainAlbumListType
import io.github.nizarcan.odea.domain.model.DomainArtist
import io.github.nizarcan.odea.domain.model.DomainArtistInfo
import io.github.nizarcan.odea.domain.model.DomainGenre
import io.github.nizarcan.odea.domain.model.DomainPlaybackState
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.domain.model.DomainSearchResult
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.DomainUser
import io.github.nizarcan.odea.domain.model.audiobook.DomainAudiobookLibrary
import io.github.nizarcan.odea.domain.model.audiobook.DomainAudiobookSearchResult
import io.github.nizarcan.odea.domain.model.audiobook.DomainAudiobookShelf
import io.github.nizarcan.odea.domain.model.audiobook.DomainBookAuthor
import io.github.nizarcan.odea.domain.model.audiobook.DomainSeries
import io.github.nizarcan.odea.domain.model.ListeningDeviceInfo
import io.github.nizarcan.odea.domain.model.ListeningSession
import io.github.nizarcan.odea.domain.model.ServerLyrics
import io.github.nizarcan.odea.domain.server.AudiobookServer
import io.github.nizarcan.odea.domain.server.MusicServer
import io.github.nizarcan.odea.domain.server.ProgressServer
import io.github.nizarcan.odea.domain.server.ServerCredentials
import io.github.nizarcan.odea.domain.server.ServerException
import io.github.nizarcan.odea.domain.server.ServerInfo
import io.github.nizarcan.odea.domain.server.ServerStatus
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.AbsBase64
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.AudiobookshelfClient
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsDeviceInfo
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsItemsPage
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsLibrary
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsPlaySessionRequest
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsProgressUpdateRequest
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsSessionCloseRequest
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsSessionSyncRequest
import io.github.nizarcan.odea.domain.server.audiobookshelf.mapper.authorImageUrl
import io.github.nizarcan.odea.domain.server.audiobookshelf.mapper.toDomainAlbum
import io.github.nizarcan.odea.domain.server.audiobookshelf.mapper.toDomainArtist
import io.github.nizarcan.odea.domain.server.audiobookshelf.mapper.toDomainProgress
import io.github.nizarcan.odea.domain.server.audiobookshelf.mapper.toDomainBook
import io.github.nizarcan.odea.domain.server.audiobookshelf.mapper.toDomainSongs
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.time.Duration.Companion.seconds

/**
 * [MusicServer] implementation for Audiobookshelf.
 *
 * ABS books are exposed as albums, their audio tracks as songs and the book authors as artists.
 * Playlists, lyrics, radio, chat and progress reporting are intentionally unsupported in this phase.
 */
class AudiobookshelfMusicServer(
	baseUrl: String,
	engine: HttpClientEngine,
	credentials: ServerCredentials.Audiobookshelf
) : MusicServer, ProgressServer, AudiobookServer {
	private val baseUrl = baseUrl.trimEnd('/')

	/**
	 * Invoked whenever the access/refresh token pair rotates, so the app can persist the new pair.
	 */
	var onTokensRefreshed: ((accessToken: String, refreshToken: String) -> Unit)? = null

	/**
	 * The token pair currently used by this server. It can differ from the constructor credentials
	 * once the client has refreshed them.
	 */
	val currentTokens: Pair<String, String>
		get() = client.tokens()

	private val client = AudiobookshelfClient(
		baseUrl = baseUrl,
		engine = engine,
		accessToken = credentials.accessToken,
		refreshToken = credentials.refreshToken,
		onTokensRefreshed = { accessToken, refreshToken ->
			onTokensRefreshed?.invoke(accessToken, refreshToken)
		}
	)

	private val librariesMutex = Mutex()

	@Volatile
	private var cachedLibraries: List<AbsLibrary>? = null

	override suspend fun ping(): ServerStatus {
		client.ping()
		return ServerStatus(
			serverVersion = null,
			version = null,
			type = SERVER_TYPE,
			isOpenSubsonic = false
		)
	}

	override suspend fun serverInfo(): ServerInfo {
		val status = client.status()
		return ServerInfo(
			serverVersion = status.serverVersion,
			version = status.serverVersion,
			type = SERVER_TYPE,
			isOpenSubsonic = false
		)
	}

	override suspend fun currentUser(): DomainUser {
		val user = client.me()
		return DomainUser(
			username = user.username?.takeIf { it.isNotBlank() } ?: "Audiobookshelf User",
			email = user.email?.takeIf { it.isNotBlank() },
			roles = user.type?.takeIf { it.isNotBlank() }?.let { setOf(it) } ?: emptySet()
		)
	}

	override suspend fun getAlbums(
		type: DomainAlbumListType,
		size: Int,
		offset: Int
	): List<DomainAlbum> {
		if (size <= 0) return emptyList()

		val libraries = bookLibraries()
		if (libraries.isEmpty()) return emptyList()

		val query = type.toItemQuery()

		if (type is DomainAlbumListType.Random) {
			val wanted = (offset + size).coerceAtMost(RANDOM_ALBUM_LIMIT)
			val albums = fetchAlbumRange(libraries, query, offset = 0, size = wanted)
			return albums.shuffled().drop(offset).take(size)
		}

		if (type is DomainAlbumListType.ByYear) {
			val albums = fetchAlbumRange(libraries, query, offset = 0, size = BY_YEAR_ALBUM_LIMIT)
			return albums
				.filter { album -> album.year?.let { it in type.fromYear..type.toYear } == true }
				.drop(offset)
				.take(size)
		}

		return fetchAlbumRange(libraries, query, offset = offset, size = size)
	}

	override suspend fun getAlbum(id: String): DomainAlbum {
		val item = client.item(id)
		return item.toDomainAlbum(songs = item.toDomainSongs())
	}

	override suspend fun getSong(id: String): DomainSong {
		val parsed = parseSongId(id)
		if (parsed == null) {
			// legacy/foreign id: fall back to the first track of the item
			val item = client.item(id)
			return item.toDomainSongs().firstOrNull()
				?: throw ServerException("No audio tracks found for Audiobookshelf item $id")
		}

		val item = client.item(parsed.itemId)
		val songs = item.toDomainSongs()
		return songs.firstOrNull { it.id == id }
			?: songs.firstOrNull { parseSongId(it.id)?.ino == parsed.ino }
			?: throw ServerException(
				"Audiobookshelf track ${parsed.ino} not found in item ${parsed.itemId}"
			)
	}

	override suspend fun getArtists(): List<DomainArtist> {
		return bookLibraries()
			.flatMap { library ->
				library.id?.let { client.authors(it) }.orEmpty()
			}
			.distinctBy { it.id }
			.map { it.toDomainArtist(baseUrl) }
	}

	override suspend fun getArtistInfo(id: String): DomainArtistInfo {
		val author = client.author(id)
		val hasImage = !author.imagePath.isNullOrBlank()

		return DomainArtistInfo(
			musicBrainzId = null,
			biography = author.description?.takeIf { it.isNotBlank() },
			smallImageUrl = if (hasImage) {
				authorImageUrl(baseUrl, id, AudiobookshelfCoverArt.widthFor(300))
			} else {
				null
			},
			mediumImageUrl = if (hasImage) {
				authorImageUrl(baseUrl, id, AudiobookshelfCoverArt.widthFor(600))
			} else {
				null
			},
			largeImageUrl = if (hasImage) {
				authorImageUrl(baseUrl, id, AudiobookshelfCoverArt.widthFor(1000))
			} else {
				null
			},
			lastFmUrl = null,
			similarArtists = emptyList()
		)
	}

	override suspend fun getAlbumInfo(id: String): DomainAlbumInfo {
		val item = client.item(id)
		val description = item.media?.metadata?.description
			?.takeIf { it.isNotBlank() }

		return DomainAlbumInfo(
			musicBrainzId = null,
			largeImageUrl = getCoverArtUrl(id, "1000"),
			mediumImageUrl = getCoverArtUrl(id, "600"),
			smallImageUrl = getCoverArtUrl(id, "300"),
			lastFmUrl = null,
			notes = description
		)
	}

	override suspend fun getGenres(): List<DomainGenre> {
		val libraries = bookLibraries()
		val genreNames = libraries
			.flatMap { library ->
				library.id?.let { client.filterData(it).genres }.orEmpty()
			}
			.distinct()

		if (genreNames.isEmpty()) return emptyList()

		// filterdata only returns genre names, so the album counts (and a few covers) need one
		// bounded-concurrency query per genre per library
		val semaphore = Semaphore(GENRE_QUERY_CONCURRENCY)

		return coroutineScope {
			genreNames.map { genre ->
				async {
					semaphore.withPermit { genre.toDomainGenre(libraries) }
				}
			}.awaitAll()
		}
	}

	private suspend fun String.toDomainGenre(libraries: List<AbsLibrary>): DomainGenre {
		val filter = "genres.${AbsBase64.encode(toByteArray())}"
		var albumCount = 0
		val coverArtIds = mutableListOf<String>()

		for (library in libraries) {
			val libraryId = library.id ?: continue
			val page = client.items(
				libraryId = libraryId,
				sort = SORT_TITLE,
				desc = false,
				page = 0,
				limit = GENRE_COVER_COUNT,
				filter = filter
			)

			albumCount += page.total
			if (coverArtIds.size < GENRE_COVER_COUNT) {
				coverArtIds += page.results
					.mapNotNull { it.id }
					.take(GENRE_COVER_COUNT - coverArtIds.size)
			}
		}

		return DomainGenre(
			name = this,
			albumCount = albumCount,
			songCount = 0,
			coverArtIds = coverArtIds
		)
	}

	override suspend fun getPlaylists(): List<DomainPlaylist> = emptyList()

	override suspend fun getPlaylist(id: String): DomainPlaylist =
		throw ServerException("Not supported by Audiobookshelf")

	override suspend fun getSimilarSongs(id: String, count: Int): List<DomainSong> = emptyList()

	override suspend fun search(query: String): DomainSearchResult {
		if (query.isBlank()) return DomainSearchResult()

		val libraries = bookLibraries()
		val albums = mutableListOf<DomainAlbum>()
		val artists = mutableListOf<DomainArtist>()

		for (library in libraries) {
			val libraryId = library.id ?: continue
			val result = runCatching { client.search(libraryId, query) }.getOrNull() ?: continue

			albums += result.book.mapNotNull { it.libraryItem?.toDomainAlbum() }
			artists += result.authors.map { it.toDomainArtist(baseUrl) }
		}

		return DomainSearchResult(
			albums = albums.distinctBy { it.id },
			artists = artists.distinctBy { it.id },
			songs = emptyList()
		)
	}

	override suspend fun getLyrics(songId: String): ServerLyrics? = null

	override suspend fun star(id: String) = Unit

	override suspend fun unstar(id: String) = Unit

	override suspend fun setRating(id: String, rating: Int) = Unit

	override suspend fun scrobble(id: String, submission: Boolean, time: Instant?) = Unit

	override suspend fun reportPlayback(
		id: String,
		positionMs: Long,
		state: DomainPlaybackState,
		playbackRate: Float
	) = Unit

	override suspend fun createPlaylist(name: String, songIds: List<String>): DomainPlaylist =
		throw ServerException("Not supported by Audiobookshelf")

	override suspend fun updatePlaylist(
		id: String,
		name: String?,
		comment: String?,
		public: Boolean?,
		songIdsToAdd: List<String>,
		songIndicesToRemove: List<Int>
	) = throw ServerException("Not supported by Audiobookshelf")

	override suspend fun deletePlaylist(id: String) =
		throw ServerException("Not supported by Audiobookshelf")

	override suspend fun getPlaybackStreamUrl(
		id: String,
		bitrateKbps: Int,
		format: String?,
		skipTranscodeDecisions: Boolean
	): String {
		// ABS streams the original file; bitrate/format transcoding is not used in this phase.
		val parsed = parseSongId(id)
			?: throw ServerException("Invalid Audiobookshelf song id: $id")
		val token = client.freshAccessToken()

		return "$baseUrl/api/items/${parsed.itemId}/file/${parsed.ino}?token=$token"
	}

	override suspend fun getProgress(albumId: String): DomainBookProgress? =
		client.mediaProgress(albumId)?.toDomainProgress()

	override suspend fun getAllProgress(): List<DomainBookProgress> =
		client.allProgress().mapNotNull { it.toDomainProgress() }

	override suspend fun updateProgress(
		albumId: String,
		currentTime: Duration,
		duration: Duration,
		isFinished: Boolean
	) {
		client.updateProgress(
			itemId = albumId,
			request = AbsProgressUpdateRequest(
				currentTime = currentTime.toSeconds(),
				duration = duration.toSeconds(),
				progress = if (duration > Duration.ZERO) {
					(currentTime / duration).coerceIn(0.0, 1.0)
				} else {
					0.0
				},
				isFinished = isFinished
			)
		)
	}

	override suspend fun startListeningSession(
		albumId: String,
		deviceInfo: ListeningDeviceInfo
	): ListeningSession {
		val response = client.startPlaySession(
			itemId = albumId,
			request = AbsPlaySessionRequest(
				deviceInfo = AbsDeviceInfo(
					clientName = deviceInfo.clientName,
					clientVersion = deviceInfo.clientVersion,
					deviceId = deviceInfo.deviceId,
					manufacturer = deviceInfo.manufacturer,
					model = deviceInfo.model
				)
			)
		)

		val sessionId = response.id?.takeIf { it.isNotBlank() }
			?: throw ServerException("Audiobookshelf did not return a playback session id")

		return ListeningSession(
			id = sessionId,
			currentTime = response.currentTime?.seconds ?: Duration.ZERO,
			duration = response.duration?.seconds ?: Duration.ZERO
		)
	}

	override suspend fun syncListeningSession(
		sessionId: String,
		currentTime: Duration,
		timeListened: Duration,
		duration: Duration
	) {
		client.syncPlaySession(
			sessionId = sessionId,
			request = AbsSessionSyncRequest(
				currentTime = currentTime.toSeconds(),
				timeListened = timeListened.toSeconds(),
				duration = duration.toSeconds()
			)
		)
	}

	override suspend fun closeListeningSession(
		sessionId: String,
		currentTime: Duration,
		timeListened: Duration
	) {
		client.closePlaySession(
			sessionId = sessionId,
			request = AbsSessionCloseRequest(
				currentTime = currentTime.toSeconds(),
				timeListened = timeListened.toSeconds()
			)
		)
	}

	private fun Duration.toSeconds(): Double = inWholeMilliseconds / 1000.0

	override suspend fun getLibraries(): List<DomainAudiobookLibrary> =
		client.libraries().mapNotNull { library ->
			val id = library.id ?: return@mapNotNull null
			DomainAudiobookLibrary(
				id = id,
				name = library.name.orEmpty(),
				mediaType = library.mediaType.orEmpty()
			)
		}

	override suspend fun getSeries(): List<DomainSeries> {
		val libraryId = bookLibraries().firstOrNull()?.id ?: return emptyList()
		val result = mutableListOf<DomainSeries>()
		var page = 0

		while (true) {
			val pageResult = client.series(libraryId, page, SERIES_PAGE_SIZE)
			if (pageResult.results.isEmpty()) break

			result += pageResult.results.mapNotNull { series ->
				val seriesId = series.id ?: return@mapNotNull null
				DomainSeries(
					id = seriesId,
					name = series.name.orEmpty(),
					description = series.description,
					books = emptyList()
				)
			}

			if (pageResult.results.size < SERIES_PAGE_SIZE) break
			page++
		}

		return result
	}

	override suspend fun getPersonalizedShelves(): List<DomainAudiobookShelf> {
		val libraryId = bookLibraries().firstOrNull()?.id ?: return emptyList()

		return client.personalized(libraryId, limit = PERSONALIZED_SHELF_LIMIT)
			.filter { it.type == "book" }
			.mapNotNull { shelf ->
				val shelfId = shelf.id ?: return@mapNotNull null
				DomainAudiobookShelf(
					id = shelfId,
					label = shelf.label ?: shelfId,
					type = shelf.type ?: "book",
					albumIds = shelf.entities.mapNotNull { it.id }
				)
			}
	}

	override suspend fun searchAudiobooks(query: String): DomainAudiobookSearchResult {
		if (query.isBlank()) return DomainAudiobookSearchResult()

		val libraryId = bookLibraries().firstOrNull()?.id ?: return DomainAudiobookSearchResult()
		val result = client.search(libraryId, query, limit = SEARCH_LIMIT)

		return DomainAudiobookSearchResult(
			albumIds = result.book.mapNotNull { it.libraryItem?.id },
			authors = result.authors.mapNotNull { author ->
				val authorId = author.id ?: return@mapNotNull null
				DomainBookAuthor(id = authorId, name = author.name.orEmpty())
			},
			series = result.series.mapNotNull { item ->
				val series = item.series ?: return@mapNotNull null
				val seriesId = series.id ?: return@mapNotNull null
				DomainSeries(
					id = seriesId,
					name = series.name.orEmpty(),
					description = series.description
				)
			},
			narrators = result.narrators.mapNotNull { it.name?.takeIf(String::isNotBlank) }
		)
	}

	override suspend fun markFinished(albumId: String, duration: Duration) {
		client.updateProgress(
			itemId = albumId,
			request = AbsProgressUpdateRequest(
				currentTime = duration.toSeconds(),
				duration = duration.toSeconds(),
				progress = 1.0,
				isFinished = true
			)
		)
	}

	override suspend fun markUnfinished(albumId: String, duration: Duration) {
		client.updateProgress(
			itemId = albumId,
			request = AbsProgressUpdateRequest(
				currentTime = 0.0,
				duration = duration.toSeconds(),
				progress = 0.0,
				isFinished = false
			)
		)
	}

	override fun resizeCoverArtUrl(url: String, sizePx: Int): String =
		AudiobookshelfCoverArt.withWidth(url, sizePx)

	override fun getCoverArtUrl(id: String, size: String?): String {
		val width = AudiobookshelfCoverArt.widthFor(size?.toIntOrNull())
		val authorId = parseAuthorCoverId(id)

		if (authorId != null) return authorImageUrl(baseUrl, authorId, width)

		return buildString {
			append(baseUrl)
			append("/api/items/")
			append(id)
			append("/cover?width=")
			append(width)
		}
	}

	override suspend fun getCoverArt(id: String, size: String?): ByteArray {
		val width = AudiobookshelfCoverArt.widthFor(size?.toIntOrNull())
		val authorId = parseAuthorCoverId(id)
		val path = if (authorId != null) "/api/authors/$authorId/image" else "/api/items/$id/cover"
		val params = mapOf("width" to width.toString())

		val bytes = client.getBytes(path, params)
		if (bytes.isNotEmpty()) return bytes

		// Audiobookshelf answers some covers with an empty 200 when a (large) width is requested,
		// fall back to the original image rather than handing an empty body to the caller
		if (params.isNotEmpty()) {
			val fallback = client.getBytes(path)
			if (fallback.isNotEmpty()) return fallback
		}

		throw ServerException("Audiobookshelf returned an empty cover for $id")
	}

	override fun getAvatarUrl(username: String): String? = null

	override fun parseResponseError(contentType: String?, body: String): ServerException? {
		if (body.isBlank()) return null

		return runCatching {
			val json = Json.parseToJsonElement(body) as? JsonObject ?: return null
			val message = json["message"]?.jsonPrimitive?.contentOrNull
				?: json["error"]?.jsonPrimitive?.contentOrNull
			message?.takeIf { it.isNotBlank() }?.let { ServerException(it) }
		}.getOrNull()
	}

	/**
	 * For tests: refresh the access token unconditionally, bypassing the expiry check.
	 */
	internal suspend fun forceTokenRefreshForTest(): String = client.forceRefresh()

	/**
	 * For tests: removes the listening progress of [albumId] so the test account stays clean.
	 */
	internal suspend fun deleteProgressForTest(albumId: String) {
		val progressId = client.mediaProgress(albumId)?.id ?: return
		client.deleteProgress(progressId)
	}

	private suspend fun bookLibraries(): List<AbsLibrary> {
		cachedLibraries?.let { return it }

		return librariesMutex.withLock {
			cachedLibraries ?: client.libraries()
				.filter { it.mediaType == MEDIA_TYPE_BOOK && !it.id.isNullOrBlank() }
				.also { cachedLibraries = it }
		}
	}

	private suspend fun fetchAlbumRange(
		libraries: List<AbsLibrary>,
		query: AbsItemQuery,
		offset: Int,
		size: Int
	): List<DomainAlbum> {
		if (size <= 0) return emptyList()

		val albums = mutableListOf<DomainAlbum>()
		var skip = offset
		var remaining = size

		for (library in libraries) {
			if (remaining <= 0) break
			val libraryId = library.id ?: continue

			// When starting from the beginning of a library (or the only library), read `total`
			// from the first real page instead of issuing a separate `limit = 1` probe request.
			var cachedFirstPage: AbsItemsPage? = null
			val total = if (skip == 0 || libraries.size == 1) {
				val firstPageIndex = skip / PAGE_SIZE
				val pageResponse = client.items(
					libraryId,
					query.sort,
					query.descending,
					page = firstPageIndex,
					limit = PAGE_SIZE,
					filter = query.filter
				)
				cachedFirstPage = pageResponse
				pageResponse.total
			} else {
				client
					.items(libraryId, query.sort, query.descending, page = 0, limit = 1, filter = query.filter)
					.total
			}

			if (skip >= total) {
				skip -= total
				continue
			}

			val start = skip
			skip = 0
			val end = minOf(start + remaining, total)
			var cursor = start
			var page = start / PAGE_SIZE

			while (cursor < end) {
				val results = if (cachedFirstPage != null) {
					cachedFirstPage.results.also { cachedFirstPage = null }
				} else {
					client
						.items(libraryId, query.sort, query.descending, page, PAGE_SIZE, query.filter)
						.results
				}
				if (results.isEmpty()) break

				val pageStart = page * PAGE_SIZE
				val from = (cursor - pageStart).coerceAtLeast(0)
				val to = minOf(results.size, end - pageStart)
				if (to <= from) break

				albums += results.subList(from, to).map { it.toDomainAlbum() }
				cursor += to - from
				page++
			}

			remaining -= cursor - start
		}

		return albums
	}

	private fun DomainAlbumListType.toItemQuery(): AbsItemQuery = when (this) {
		is DomainAlbumListType.AlphabeticalByName ->
			AbsItemQuery(sort = SORT_TITLE, descending = false)

		is DomainAlbumListType.AlphabeticalByArtist ->
			AbsItemQuery(sort = SORT_AUTHOR, descending = false)

		is DomainAlbumListType.Newest ->
			AbsItemQuery(sort = "addedAt", descending = true)

		// ABS sorts progress by the media-progress update time, and the filter excludes books the
		// user has never started (otherwise Recent would return the entire library)
		is DomainAlbumListType.Recent ->
			AbsItemQuery(
				sort = "progress",
				descending = true,
				filter = "progress.${AbsBase64.encode("in-progress".toByteArray())}"
			)

		is DomainAlbumListType.Year, is DomainAlbumListType.ByYear ->
			AbsItemQuery(sort = SORT_YEAR, descending = true)

		is DomainAlbumListType.ByGenre ->
			AbsItemQuery(
				sort = SORT_TITLE,
				descending = false,
				filter = "genres.${AbsBase64.encode(genre.toByteArray())}"
			)

		is DomainAlbumListType.Random ->
			AbsItemQuery(sort = SORT_TITLE, descending = false)

		// ABS has no play-count based sort, "newest" is the closest approximation
		is DomainAlbumListType.Frequent, is DomainAlbumListType.Highest ->
			AbsItemQuery(sort = "addedAt", descending = true)
	}

	private data class AbsItemQuery(
		val sort: String,
		val descending: Boolean,
		val filter: String? = null
	)

	private companion object {
		const val SERVER_TYPE = "audiobookshelf"
		const val MEDIA_TYPE_BOOK = "book"
		const val PAGE_SIZE = 100
		const val RANDOM_ALBUM_LIMIT = 2_000
		const val BY_YEAR_ALBUM_LIMIT = 2_000
		const val GENRE_QUERY_CONCURRENCY = 4
		const val GENRE_COVER_COUNT = 4
		const val PERSONALIZED_SHELF_LIMIT = 10
		const val SEARCH_LIMIT = 25
		const val SERIES_PAGE_SIZE = 100

		const val SORT_TITLE = "media.metadata.title"
		const val SORT_AUTHOR = "media.metadata.authorName"
		const val SORT_YEAR = "media.metadata.publishedYear"
	}
}
