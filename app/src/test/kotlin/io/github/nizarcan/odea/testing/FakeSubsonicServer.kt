/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.testing

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Instant

class FakeSubsonicServer {
	data class FakeAlbum(
		val id: String,
		val name: String,
		val artistId: String = "artist-1",
		val artist: String = "Artist 1",
		val songs: List<FakeSong>,
		val reportedSongCount: Int = songs.size
	)

	data class FakeSong(val id: String, val title: String = id)

	data class FakePlaylist(
		val id: String,
		val name: String,
		val songIds: List<String>,
		val owner: String? = USERNAME,
		val revision: Long = 0,
		val validUntil: Instant? = null,
		val reportedSongCount: Int = songIds.size
	)

	@Volatile
	var albums: List<FakeAlbum> = emptyList()

	@Volatile
	var playlists: List<FakePlaylist> = emptyList()

	@Volatile
	var isAdmin: Boolean = true

	@Volatile
	var serverType: String = "navidrome"

	@Volatile
	var intercept: suspend (FakeRequest) -> FakeResponse? = { null }

	data class FakeRequest(val endpoint: String, val params: Map<String, String>)

	data class FakeResponse(val status: Int = 200, val body: String)

	private val lock = Any()
	private val recorded = mutableListOf<FakeRequest>()

	val requests: List<FakeRequest>
		get() = synchronized(lock) { recorded.toList() }

	fun count(endpoint: String): Int = synchronized(lock) {
		recorded.count { it.endpoint == endpoint }
	}

	fun resetRequests() {
		synchronized(lock) { recorded.clear() }
	}

	private data class SongEntry(val album: FakeAlbum, val song: FakeSong, val index: Int)

	private data class ArtistEntry(val id: String, val name: String, val albumCount: Int)

	val engine: MockEngine = MockEngine { request ->
		val fakeRequest = request.fakeRequest()
		synchronized(lock) { recorded.add(fakeRequest) }
		val interceptor = intercept
		val override = interceptor(fakeRequest)
		val response = override ?: handle(fakeRequest)
		respond(
			content = response.body,
			status = HttpStatusCode.fromValue(response.status),
			headers = headersOf(HttpHeaders.ContentType, "application/json")
		)
	}

	private suspend fun HttpRequestData.fakeRequest(): FakeRequest {
		val path = url.encodedPath
		val params = linkedMapOf<String, String>()
		url.parameters.entries().forEach { entry ->
			params[entry.key] = entry.value.joinToString(",")
		}

		val endpoint = when {
			path.startsWith("/rest/") && path.endsWith(".view") ->
				path.removePrefix("/rest/").removeSuffix(".view")

			path == "/auth/login" -> "auth/login"

			path == "/api/song" -> "api/song"

			path.startsWith("/api/song/") -> {
				params["id"] = path.removePrefix("/api/song/")
				"api/song/{id}"
			}

			else -> path.removePrefix("/")
		}

		if (path == "/auth/login") {
			val body = runCatching { body.toByteArray().decodeToString() }.getOrNull()
			if (!body.isNullOrBlank()) {
				runCatching {
					parseJson(body).jsonObject.forEach { (key, value) ->
						(value as? JsonPrimitive)?.contentOrNull?.let { params[key] = it }
					}
				}
			}
		}

		return FakeRequest(endpoint, params)
	}

	private fun handle(request: FakeRequest): FakeResponse {
		val currentAlbums = albums
		val currentPlaylists = playlists
		val entries = currentAlbums.flatMap { album ->
			album.songs.mapIndexed { index, song -> SongEntry(album, song, index) }
		}

		return when (request.endpoint) {
			"ping", "scrobble", "reportPlayback", "star", "unstar" -> success()
			"getOpenSubsonicExtensions" -> success(
				"openSubsonicExtensions",
				buildJsonArray {
					add(extensionJson("transcoding", 1))
					add(extensionJson("transcodeOffset", 1))
					add(extensionJson("playbackReport", 1))
				}
			)

			"getUser" -> success("user", userJson())
			"getGenres" -> success("genres", genresJson(currentAlbums))
			"getArtists" -> success("artists", artistsJson(currentAlbums))
			"getPlaylists" -> success(
				"playlists",
				buildJsonObject {
					putJsonArray("playlist") {
						currentPlaylists.forEach { add(playlistJson(it, includeSongs = false)) }
					}
				}
			)

			"getPlaylist" -> {
				val playlist = currentPlaylists.firstOrNull { it.id == request.params["id"] }
				if (playlist == null) {
					error(70, "Playlist not found")
				} else {
					success("playlist", playlistJson(playlist, includeSongs = true))
				}
			}

			"getAlbumList2" -> success(
				"albumList2",
				buildJsonObject {
					putJsonArray("album") {
						albumList(currentAlbums, request.params).forEach { album ->
							add(albumJson(album, includeSongs = false))
						}
					}
				}
			)

			"getAlbum" -> {
				val album = currentAlbums.firstOrNull { it.id == request.params["id"] }
				if (album == null) {
					error(70, "Album not found")
				} else {
					success("album", albumJson(album, includeSongs = true))
				}
			}

			"getSong" -> {
				val entry = entries.firstOrNull { it.song.id == request.params["id"] }
				if (entry == null) {
					error(70, "Song not found")
				} else {
					success("song", songJson(entry.album, entry.song, entry.index))
				}
			}

			"search3" -> success(
				"searchResult3",
				searchJson(currentAlbums, entries, request.params)
			)

			"getInternetRadioStations" -> success(
				"internetRadioStations",
				buildJsonObject { putJsonArray("internetRadioStation") {} }
			)

			"getChatMessages" -> FakeResponse(status = 410, body = "")

			"auth/login" -> FakeResponse(body = """{"token":"fake-token"}""")

			"api/song" -> FakeResponse(
				body = nativeAlbumSongs(currentAlbums, request.params).toString()
			)

			"api/song/{id}" -> {
				val entry = entries.firstOrNull { it.song.id == request.params["id"] }
				if (entry == null) {
					FakeResponse(status = 404, body = """{"error":"not found"}""")
				} else {
					FakeResponse(body = nativeSongJson(entry).toString())
				}
			}

			else -> error(0, "Endpoint ${request.endpoint} not implemented")
		}
	}

	private fun success(payloadKey: String? = null, payload: JsonArray? = null): FakeResponse =
		envelope(payloadKey, payload)

	private fun success(payloadKey: String, payload: JsonObject): FakeResponse =
		envelope(payloadKey, payload)

	private fun success(): FakeResponse = envelope(null, null)

	private fun envelope(payloadKey: String?, payload: Any?): FakeResponse {
		val body = buildJsonObject {
			putJsonObject("subsonic-response") {
				put("status", "ok")
				put("version", API_VERSION)
				put("type", serverType)
				put("serverVersion", SERVER_VERSION)
				put("openSubsonic", true)
				when (payload) {
					is JsonObject -> if (payloadKey != null) put(payloadKey, payload)
					is JsonArray -> if (payloadKey != null) put(payloadKey, payload)
				}
			}
		}
		return FakeResponse(body = body.toString())
	}

	private fun extensionJson(name: String, vararg versions: Int): JsonObject =
		buildJsonObject {
			put("name", name)
			putJsonArray("versions") { versions.forEach { add(it) } }
		}

	private fun userJson(): JsonObject = buildJsonObject {
		put("username", USERNAME)
		put("email", "$USERNAME@example.com")
		put("scrobblingEnabled", true)
		putJsonArray("folder") { add(0) }
		put("adminRole", isAdmin)
		put("playlistRole", true)
		put("coverArtRole", true)
		put("shareRole", true)
		put("streamRole", true)
	}

	private fun genresJson(currentAlbums: List<FakeAlbum>): JsonArray {
		val albumCounts = mutableMapOf<String, Int>()
		val songCounts = mutableMapOf<String, Int>()
		currentAlbums.forEach { album ->
			genreList(album.id).forEach { genre ->
				albumCounts[genre] = (albumCounts[genre] ?: 0) + 1
			}
			album.songs.forEach { song ->
				genreList(song.id).forEach { genre ->
					songCounts[genre] = (songCounts[genre] ?: 0) + 1
				}
			}
		}

		return buildJsonArray {
			GENRES.forEach { genre ->
				val albumCount = albumCounts[genre] ?: 0
				val songCount = songCounts[genre] ?: 0
				if (albumCount > 0 || songCount > 0) {
					add(
						buildJsonObject {
							put("value", genre)
							put("albumCount", albumCount)
							put("songCount", songCount)
						}
					)
				}
			}
		}
	}

	private fun artistsJson(currentAlbums: List<FakeAlbum>): JsonObject {
		val groups = artistEntries(currentAlbums)
		val byIndex = groups
			.sortedWith(compareBy({ it.name.lowercase() }, { it.id }))
			.groupBy { indexName(it.name) }

		return buildJsonObject {
			put("ignoredArticles", "The El La Los Las Le Les")
			putJsonArray("index") {
				byIndex.keys.sorted().forEach { index ->
					add(
						buildJsonObject {
							put("name", index)
							putJsonArray("artist") {
								byIndex.getValue(index).forEach { artist ->
									add(artistJson(artist))
								}
							}
						}
					)
				}
			}
		}
	}

	private fun artistEntries(currentAlbums: List<FakeAlbum>): List<ArtistEntry> {
		val counts = linkedMapOf<String, Pair<String, Int>>()
		currentAlbums.forEach { album ->
			val existing = counts[album.artistId]
			counts[album.artistId] = if (existing == null) {
				album.artist to 1
			} else {
				existing.first to existing.second + 1
			}
		}
		return counts.map { (id, pair) -> ArtistEntry(id, pair.first, pair.second) }
	}

	private fun indexName(name: String): String {
		val first = name.firstOrNull()?.uppercaseChar()
		return if (first != null && first.isLetter()) first.toString() else "#"
	}

	private fun artistJson(artist: ArtistEntry): JsonObject {
		val s = seed(artist.id)
		return buildJsonObject {
			put("id", artist.id)
			put("name", artist.name)
			put("albumCount", artist.albumCount)
			put("coverArt", "artist-cover-${artist.id}")
			put("artistImageUrl", "https://artwork.test/artist/${artist.id}.jpg")
			if (s % 3 == 0) put("starred", instantString(90_000_000L + s * 60L))
			if (s % 4 != 0) put("userRating", (s % 5) + 1)
			put("sortName", artist.name.lowercase())
			put("musicBrainzId", musicBrainzId("artist", artist.id))
			putJsonArray("roles") { add("albumartist") }
			put("isExternal", false)
		}
	}

	private fun artistRefJson(id: String, name: String): JsonObject = buildJsonObject {
		put("id", id)
		put("name", name)
	}

	private fun albumList(
		currentAlbums: List<FakeAlbum>,
		params: Map<String, String>
	): List<FakeAlbum> {
		val sorted = when (params["type"]) {
			null, "alphabeticalByName" -> currentAlbums.sortedWith(
				compareBy({ it.name.lowercase() }, { it.id })
			)

			"alphabeticalByArtist" -> currentAlbums.sortedWith(
				compareBy({ it.artist.lowercase() }, { it.name.lowercase() }, { it.id })
			)

			"newest" -> currentAlbums.sortedWith(
				compareByDescending<FakeAlbum> { numericIndex(it.id) }
					.thenBy { it.name.lowercase() }
					.thenBy { it.id }
			)

			"recent" -> currentAlbums.sortedWith(
				compareByDescending<FakeAlbum> { albumPlayCount(it.id) }
					.thenBy { it.name.lowercase() }
					.thenBy { it.id }
			)

			"highest" -> currentAlbums.sortedWith(
				compareByDescending<FakeAlbum> { albumRating(it.id) ?: 0 }
					.thenBy { it.name.lowercase() }
					.thenBy { it.id }
			)

			"frequent" -> currentAlbums.sortedWith(
				compareByDescending<FakeAlbum> { albumPlayCount(it.id) }
					.thenBy { it.id }
			)

			"starred" -> currentAlbums
				.filter { albumStarred(it.id) }
				.sortedWith(compareBy({ it.name.lowercase() }, { it.id }))

			"random" -> currentAlbums.sortedWith(compareBy({ seed(it.id) }, { it.id }))

			else -> currentAlbums
		}

		val offset = (params["offset"]?.toIntOrNull() ?: 0).coerceAtLeast(0)
		val size = (params["size"]?.toIntOrNull() ?: sorted.size).coerceAtLeast(0)
		return sorted.drop(offset).take(size)
	}

	private fun searchJson(
		currentAlbums: List<FakeAlbum>,
		entries: List<SongEntry>,
		params: Map<String, String>
	): JsonObject {
		val query = params["query"].orEmpty()
		fun matches(vararg values: String?): Boolean {
			if (query.isEmpty()) return true
			return values.any { it != null && it.contains(query, ignoreCase = true) }
		}

		val artists = artistEntries(currentAlbums)
			.filter { matches(it.name, it.id) }
			.let { slice(it, params["artistOffset"], params["artistCount"]) }
		val albums = currentAlbums
			.filter { matches(it.name, it.artist, it.id) }
			.let { slice(it, params["albumOffset"], params["albumCount"]) }
		val songs = entries
			.filter { matches(it.song.title, it.album.name, it.album.artist, it.song.id) }
			.let { slice(it, params["songOffset"], params["songCount"]) }

		if (artists.isEmpty() && albums.isEmpty() && songs.isEmpty()) {
			return JsonObject(emptyMap())
		}

		return buildJsonObject {
			if (artists.isNotEmpty()) {
				putJsonArray("artist") {
					artists.forEach { add(artistJson(it)) }
				}
			}
			if (albums.isNotEmpty()) {
				putJsonArray("album") {
					albums.forEach { add(albumJson(it, includeSongs = false)) }
				}
			}
			if (songs.isNotEmpty()) {
				putJsonArray("song") {
					songs.forEach { add(songJson(it.album, it.song, it.index)) }
				}
			}
		}
	}

	private fun <T> slice(items: List<T>, offsetParam: String?, countParam: String?): List<T> {
		val offset = (offsetParam?.toIntOrNull() ?: 0).coerceAtLeast(0)
		val count = (countParam?.toIntOrNull() ?: 20).coerceAtLeast(0)
		return items.drop(offset).take(count)
	}

	private fun albumJson(album: FakeAlbum, includeSongs: Boolean): JsonObject {
		val idx = numericIndex(album.id)
		val s = seed(album.id)
		val genres = genreList(album.id)
		val year = albumYear(album.id)
		val playCount = albumPlayCount(album.id)
		val rating = albumRating(album.id)
		val starred = albumStarred(album.id)
		val compilation = idx % 9 == 0

		return buildJsonObject {
			put("id", album.id)
			put("name", album.name)
			put("artist", album.artist)
			put("artistId", album.artistId)
			putJsonArray("artists") {
				add(artistRefJson(album.artistId, album.artist))
			}
			put("displayArtist", album.artist)
			put("year", year)
			put("coverArt", coverArtId(album.id))
			put("genre", genres.first())
			putJsonArray("genres") {
				genres.forEach { genre -> add(buildJsonObject { put("name", genre) }) }
			}
			putJsonArray("moods") {
				if (s % 3 == 0) add("mood-${s % 5 + 1}")
			}
			put("duration", album.songs.sumOf { songDurationSeconds(it.id) })
			put("created", instantString(idx * 86_400L))
			if (starred) put("starred", instantString(100_000_000L + idx * 3_600L))
			if (playCount > 0) put("played", instantString(150_000_000L + idx * 7_200L))
			put("playCount", playCount)
			if (rating != null) put("userRating", rating)
			if (idx % 6 == 0) put("version", "Deluxe Edition")
			putJsonObject("originalReleaseDate") {
				put("year", year)
				put("month", (idx % 12) + 1)
				put("day", (idx % 28) + 1)
			}
			putJsonObject("releaseDate") {
				put("year", year)
				put("month", (idx % 12) + 1)
				put("day", (idx % 28) + 1)
			}
			putJsonArray("recordLabels") {
				add(buildJsonObject { put("name", "Label ${idx % 4 + 1}") })
			}
			putJsonArray("releaseTypes") {
				add(if (compilation) "Compilation" else "Album")
				if (idx % 5 == 0) add("Remixes")
			}
			put("sortName", album.name.lowercase())
			put("musicBrainzId", musicBrainzId("album", album.id))
			put("songCount", album.reportedSongCount)
			put("isCompilation", compilation)
			putJsonArray("discTitles") {
				add(
					buildJsonObject {
						put("disc", 1)
						put("title", "Disc 1")
						put("coverArt", coverArtId(album.id))
					}
				)
			}
			if (includeSongs) {
				putJsonArray("song") {
					album.songs.forEachIndexed { index, song ->
						add(songJson(album, song, index))
					}
				}
			}
			put("isExternal", false)
		}
	}

	private fun songJson(album: FakeAlbum, song: FakeSong, index: Int): JsonObject {
		val s = seed(song.id)
		val genres = genreList(song.id)
		val suffix = songSuffix(song.id)
		val contentType = when (suffix) {
			"flac" -> "audio/flac"
			"mp3" -> "audio/mpeg"
			else -> "audio/ogg"
		}
		val bitRate = when (suffix) {
			"flac" -> 800 + (s % 400)
			"mp3" -> 320
			else -> 160 + (s % 96)
		}
		val duration = songDurationSeconds(song.id)
		val trackNumber = index + 1
		val discNumber = index / 10 + 1
		val rating = if (s % 4 == 0) null else (s % 5) + 1
		val starred = s % 5 == 0
		val playCount = if (s % 3 == 0) (s % 12) + 1 else 0
		val path = songPath(album, song, index)
		val year = albumYear(album.id)

		return buildJsonObject {
			put("id", song.id)
			put("title", song.title)
			put("artist", album.artist)
			put("artistId", album.artistId)
			putJsonArray("artists") {
				add(artistRefJson(album.artistId, album.artist))
			}
			putJsonArray("albumArtists") {
				add(artistRefJson(album.artistId, album.artist))
			}
			put("displayArtist", album.artist)
			put("displayAlbumArtist", album.artist)
			put("album", album.name)
			put("albumId", album.id)
			put("parent", album.id)
			put("comment", "Comment for ${song.id}")
			put("track", trackNumber)
			put("discNumber", discNumber)
			putJsonArray("isrc") { add("ISRC-${song.id.uppercase()}") }
			put("year", year)
			put("genre", genres.first())
			putJsonArray("genres") {
				genres.forEach { genre -> add(buildJsonObject { put("name", genre) }) }
			}
			putJsonArray("moods") {
				if (s % 3 == 0) add("mood-${s % 5 + 1}")
			}
			put("duration", duration)
			put("bpm", 70 + s % 80)
			putJsonArray("contributors") {
				add(
					buildJsonObject {
						put("role", "composer")
						put("subRole", "lyricist")
						put("artist", artistRefJson(album.artistId, album.artist))
					}
				)
			}
			put("displayComposer", "Composer ${album.artist}")
			put("playCount", playCount)
			if (rating != null) put("userRating", rating)
			put("averageRating", ((s % 46) + 5) / 10f)
			put("bitRate", bitRate)
			put("bitDepth", if (suffix == "flac") 16 + (s % 2) * 8 else 16)
			put("samplingRate", if (s % 2 == 0) 44_100 else 48_000)
			put("channelCount", if (s % 17 == 0) 1 else 2)
			putJsonObject("replayGain") {
				put("albumGain", -6.0f - (s % 30) / 10f)
				put("albumPeak", 0.9f + (s % 10) / 100f)
				put("trackGain", -7.0f - (s % 25) / 10f)
				put("trackPeak", 0.85f + (s % 10) / 100f)
				put("baseGain", -5.0f)
				put("fallbackGain", -6.0f)
			}
			put(
				"explicitStatus",
				when (s % 3) {
					0 -> "explicit"
					1 -> "clean"
					else -> ""
				}
			)
			if (s % 11 == 0) put("bookmarkPosition", 30 + s % 90)
			put("size", duration.toLong() * bitRate * 1000L / 8L + s % 4096)
			put("suffix", suffix)
			put("contentType", contentType)
			put("path", path)
			putJsonArray("works") {
				add(
					buildJsonObject {
						put("name", "Work for ${song.title}")
						put("musicBrainzId", musicBrainzId("work", song.id))
					}
				)
			}
			putJsonArray("movements") {
				if (s % 5 == 0) {
					add(
						buildJsonObject {
							put("name", "Movement 1")
							put("number", 1)
							put("count", 1)
						}
					)
				}
			}
			if (s % 4 == 0) {
				put("transcodedContentType", "audio/mpeg")
				put("transcodedSuffix", "mp3")
			}
			put("sortName", song.title.lowercase())
			if (starred) put("starred", instantString(180_000_000L + s * 60L))
			put("coverArt", coverArtId(album.id))
			put("musicBrainzId", musicBrainzId("song", song.id))
			put("isExternal", false)
		}
	}

	private fun playlistJson(playlist: FakePlaylist, includeSongs: Boolean): JsonObject {
		val idx = numericIndex(playlist.id)
		val created = instantString(idx * 43_200L)
		val changed = instantString(idx * 43_200L + 86_400L + playlist.revision)

		return buildJsonObject {
			put("id", playlist.id)
			put("name", playlist.name)
			playlist.owner?.let { put("owner", it) }
			put("comment", "Playlist ${playlist.id}")
			put("coverArt", "playlist-cover-${playlist.id}")
			put("songCount", playlist.reportedSongCount)
			put("duration", playlist.songIds.sumOf { songDurationSeconds(it) })
			put("created", created)
			put("changed", changed)
			playlist.validUntil?.let { put("validUntil", it.toString()) }
			put("public", idx % 2 == 0)
			put("readonly", false)
			putJsonArray("allowedUsers") { add(USERNAME) }
			if (includeSongs) {
				putJsonArray("entry") {
					playlist.songIds.forEach { songId ->
						val match = albums
							.asSequence()
							.flatMap { album ->
								album.songs.asSequence().mapIndexed { index, song ->
									SongEntry(album, song, index)
								}
							}
							.firstOrNull { it.song.id == songId }
						if (match != null) {
							add(songJson(match.album, match.song, match.index))
						} else {
							val fallback = FakeAlbum(
								id = "album-unknown",
								name = "Unknown Album",
								songs = listOf(FakeSong(songId))
							)
							add(songJson(fallback, fallback.songs.first(), 0))
						}
					}
				}
			}
		}
	}

	private fun nativeAlbumSongs(
		currentAlbums: List<FakeAlbum>,
		params: Map<String, String>
	): JsonArray {
		val albumId = params["_filters"]
			?.let { filters -> runCatching { parseJson(filters).jsonObject }.getOrNull() }
			?.get("album_id")
			?.let { (it as? JsonPrimitive)?.contentOrNull }

		return buildJsonArray {
			currentAlbums
				.filter { albumId == null || it.id == albumId }
				.forEach { album ->
					album.songs.forEachIndexed { index, song ->
						add(nativeSongJson(SongEntry(album, song, index)))
					}
				}
		}
	}

	private fun nativeSongJson(entry: SongEntry): JsonObject = buildJsonObject {
		put("id", entry.song.id)
		put("path", songPath(entry.album, entry.song, entry.index))
		put("libraryPath", LIBRARY_PATH)
	}

	private fun songPath(album: FakeAlbum, song: FakeSong, index: Int): String {
		val track = (index + 1).toString().padStart(2, '0')
		return "${album.artist}/${album.name}/$track - ${song.title}.${songSuffix(song.id)}"
	}

	private fun coverArtId(albumId: String): String = "cover-$albumId"

	private fun musicBrainzId(prefix: String, id: String): String = "mbid-$prefix-$id"

	private fun albumYear(albumId: String): Int = 1990 + numericIndex(albumId) % 35

	private fun albumStarred(albumId: String): Boolean = numericIndex(albumId) % 4 == 1

	private fun albumRating(albumId: String): Int? {
		val idx = numericIndex(albumId)
		return if (idx % 3 == 0) null else (idx % 5) + 1
	}

	private fun albumPlayCount(albumId: String): Int {
		val idx = numericIndex(albumId)
		return if (idx % 2 == 0 && idx % 5 != 0) (idx % 9) + 1 else 0
	}

	private fun songDurationSeconds(songId: String): Int = 120 + seed(songId) % 181

	private fun songSuffix(songId: String): String =
		AUDIO_SUFFIXES[seed(songId) % AUDIO_SUFFIXES.size]

	private fun genreList(id: String): List<String> {
		val s = seed(id)
		val primary = GENRES[s % GENRES.size]
		val secondary = GENRES[s / 7 % GENRES.size]
		return if (s % 4 == 0 && secondary != primary) listOf(primary, secondary) else listOf(primary)
	}

	private fun instantString(offsetSeconds: Long): String =
		Instant.ofEpochSecond(EPOCH_SECONDS + offsetSeconds).toString()

	companion object {
		private const val API_VERSION = "1.16.1"
		private const val SERVER_VERSION = "0.54.0"
		private const val LIBRARY_PATH = "/music"
		private const val USERNAME = "tester"
		private const val EPOCH_SECONDS = 1_700_000_000L
		private val GENRES = listOf(
			"Rock",
			"Jazz",
			"Electronic",
			"Folk",
			"Classical",
			"Hip-Hop",
			"Ambient"
		)
		private val AUDIO_SUFFIXES = listOf("flac", "mp3", "opus")
		private val json = Json { ignoreUnknownKeys = true }

		fun library(albumCount: Int, songsPerAlbum: Int): List<FakeAlbum> =
			(1..albumCount).map { albumIndex ->
				val artistIndex = (albumIndex - 1) % 5 + 1
				FakeAlbum(
					id = "album-$albumIndex",
					name = "Album $albumIndex",
					artistId = "artist-$artistIndex",
					artist = "Artist $artistIndex",
					songs = (1..songsPerAlbum).map { trackIndex ->
						FakeSong(
							id = "song-$albumIndex-$trackIndex",
							title = "Song $albumIndex-$trackIndex"
						)
					}
				)
			}

		fun error(code: Int, message: String): FakeResponse {
			val body = buildJsonObject {
				putJsonObject("subsonic-response") {
					put("status", "failed")
					put("version", API_VERSION)
					put("type", "navidrome")
					put("serverVersion", SERVER_VERSION)
					put("openSubsonic", true)
					putJsonObject("error") {
						put("code", code.toString())
						put("message", message)
					}
				}
			}
			return FakeResponse(body = body.toString())
		}

		private fun seed(id: String): Int {
			var hash = 17
			for (char in id) {
				hash = hash * 31 + char.code
			}
			return hash and 0x7fffffff
		}

		private fun numericIndex(id: String): Int =
			id.substringAfterLast('-').toIntOrNull()?.takeIf { it > 0 }
				?: (seed(id) % 50 + 1)

		private fun parseJson(text: String) = json.parseToJsonElement(text)
	}
}
