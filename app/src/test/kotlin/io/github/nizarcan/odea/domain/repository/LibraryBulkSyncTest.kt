/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.repository

import kotlinx.coroutines.runBlocking
import io.github.nizarcan.odea.domain.server.MusicServer
import io.github.nizarcan.odea.domain.server.subsonic.SubsonicMusicServer
import io.github.nizarcan.odea.testing.FakeSubsonicServer
import io.github.nizarcan.odea.testing.FakeSubsonicServer.FakeAlbum
import io.github.nizarcan.odea.testing.FakeSubsonicServer.FakeSong
import io.github.nizarcan.odea.testing.SyncTestEnvironment
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LibraryBulkSyncTest {
	private val server = FakeSubsonicServer()

	private fun withLibrary(
		albums: List<FakeAlbum>,
		navidrome: Boolean = true,
		block: suspend SyncTestEnvironment.() -> Unit
	) {
		server.albums = albums
		SyncTestEnvironment(server, navidrome).use { environment ->
			runBlocking { environment.block() }
		}
	}

	private suspend fun SyncTestEnvironment.albumIds() = database.albumDao().getAllAlbumIds().toSet()

	private suspend fun SyncTestEnvironment.songIds() = database.songDao().getAllSongIds().toSet()

	private fun songOffsets() = server.requests
		.filter { it.endpoint == "search3" }
		.map { it.params.getValue("songOffset").toInt() }

	private suspend fun SyncTestEnvironment.assertMirrorsServer() {
		assertEquals(server.albums.map { it.id }.toSet(), albumIds())
		assertEquals(server.albums.flatMap { it.songs }.map { it.id }.toSet(), songIds())
	}

	private fun failBulk(fromOffset: Int = 0) {
		server.intercept = { request ->
			val offset = request.params["songOffset"]?.toInt() ?: 0
			if (request.endpoint == "search3" && offset >= fromOffset) {
				FakeSubsonicServer.error(0, "search failed")
			} else null
		}
	}

	@Test
	fun fetchesEverySongInPagesInsteadOfPerAlbum() = withLibrary(
		FakeSubsonicServer.library(albumCount = 280, songsPerAlbum = 10) +
			FakeAlbum(id = "last", name = "Last", songs = List(214) { FakeSong("last-$it") })
	) {
		dbRepository.syncEverything().getOrThrow()

		assertMirrorsServer()
		assertEquals(3014, songIds().size)
		assertEquals(listOf(0, 500, 1000, 1500, 2000, 2500, 3000), songOffsets())
		assertEquals(0, server.count("getAlbum"))
		assertEquals(0, server.count("api/song"))
		assertTrue(server.requests.size <= 15, "took ${server.requests.size} requests")

		val search = server.requests.first { it.endpoint == "search3" }
		assertEquals("", search.params["query"])
		assertEquals("500", search.params["songCount"])
		assertEquals("0", search.params["artistCount"])
		assertEquals("0", search.params["albumCount"])
	}

	@Test
	fun aLibraryThatIsAnExactMultipleOfThePageSizeIsComplete() = withLibrary(
		FakeSubsonicServer.library(albumCount = 100, songsPerAlbum = 10)
	) {
		dbRepository.syncEverything().getOrThrow()

		assertMirrorsServer()
		assertEquals(listOf(0, 500), songOffsets())
		assertEquals(0, server.count("getAlbum"))
	}

	@Test
	fun songsBeyondTheExpectedTotalDoNotEndTheSyncEarly() = withLibrary(
		FakeSubsonicServer.library(albumCount = 100, songsPerAlbum = 10)
	) {
		val library = server.albums
		val unlisted = FakeAlbum("unlisted", "Unlisted", songs = List(300) { FakeSong("unlisted-$it") })
		server.intercept = { request ->
			if (request.endpoint == "search3") server.albums = listOf(unlisted) + library
			null
		}

		dbRepository.syncEverything().getOrThrow()

		assertMirrorsServer()
		assertEquals(listOf(0, 500, 1000), songOffsets())
		assertEquals(1, server.count("getAlbum"))
	}

	@Test
	fun theRequestCountDoesNotGrowWithTheNumberOfAlbums() {
		val counts = listOf(100 to 20, 400 to 5).map { (albumCount, songsPerAlbum) ->
			server.resetRequests()
			withLibrary(FakeSubsonicServer.library(albumCount, songsPerAlbum)) {
				server.resetRequests()
				dbRepository.syncEverything().getOrThrow()
				assertMirrorsServer()
			}
			server.requests.size
		}

		assertEquals(counts[0], counts[1])
	}

	@Test
	fun fallsBackToAlbumsWhenBulkFetchFails() = withLibrary(
		FakeSubsonicServer.library(albumCount = 30, songsPerAlbum = 5)
	) {
		failBulk()

		dbRepository.syncEverything().getOrThrow()

		assertMirrorsServer()
		assertEquals(30, server.count("getAlbum"))
	}

	@Test
	fun fallsBackToAlbumsWhenBulkFetchFindsNothing() = withLibrary(
		FakeSubsonicServer.library(albumCount = 30, songsPerAlbum = 5)
	) {
		server.intercept = { request ->
			if (request.endpoint == "search3") {
				FakeSubsonicServer.FakeResponse(
					body = """{"subsonic-response":{"status":"ok","version":"1.16.1",""" +
						""""searchResult3":{}}}"""
				)
			} else null
		}

		dbRepository.syncEverything().getOrThrow()

		assertMirrorsServer()
		assertEquals(30, server.count("getAlbum"))
	}

	@Test
	fun serversWithoutTheCapabilityAreSyncedPerAlbum() {
		server.albums = FakeSubsonicServer.library(albumCount = 30, songsPerAlbum = 5)
		SyncTestEnvironment(server, navidrome = false).use { subsonic ->
			val plain = object : MusicServer by subsonic.sessionManager.api {}
			SyncTestEnvironment(server, musicServer = plain).use { environment ->
				runBlocking {
					server.resetRequests()
					environment.dbRepository.syncEverything().getOrThrow()
					environment.assertMirrorsServer()
				}
			}
			assertTrue(subsonic.sessionManager.api is SubsonicMusicServer)
		}

		assertEquals(0, server.count("search3"))
		assertEquals(30, server.count("getAlbum"))
	}

	@Test
	fun aFailedPageDeletesNothing() = withLibrary(
		FakeSubsonicServer.library(albumCount = 120, songsPerAlbum = 10)
	) {
		dbRepository.syncEverything().getOrThrow()
		val albumsBefore = albumIds()
		val songsBefore = songIds()

		server.albums = server.albums.drop(10)
		server.intercept = { request ->
			val isSecondPage = request.endpoint == "search3" && request.params["songOffset"] == "500"
			if (isSecondPage || request.endpoint == "getAlbum") {
				FakeSubsonicServer.error(0, "server went away")
			} else null
		}

		assertTrue(dbRepository.syncEverything().isFailure)
		assertEquals(albumsBefore, albumIds())
		assertEquals(songsBefore, songIds())
	}

	@Test
	fun aFailedPageIsRecoveredPerAlbumBeforeAnythingIsDeleted() = withLibrary(
		FakeSubsonicServer.library(albumCount = 120, songsPerAlbum = 10)
	) {
		dbRepository.syncEverything().getOrThrow()
		server.albums = server.albums.drop(10)
		failBulk(fromOffset = 500)

		dbRepository.syncEverything().getOrThrow()

		assertMirrorsServer()
	}

	@Test
	fun songsThatShiftBetweenPagesAreNotLost() = withLibrary(
		FakeSubsonicServer.library(albumCount = 120, songsPerAlbum = 10)
	) {
		dbRepository.syncEverything().getOrThrow()
		server.resetRequests()
		server.intercept = { request ->
			if (request.endpoint == "search3" && request.params["songOffset"] == "500") {
				server.intercept = { null }
				val first = server.albums.first()
				server.albums = listOf(first.copy(songs = first.songs.drop(1), reportedSongCount = 9)) +
					server.albums.drop(1)
			}
			null
		}

		dbRepository.syncEverything().getOrThrow()

		val shiftedSong = server.albums[50].songs.first().id
		assertTrue(shiftedSong in songIds(), "$shiftedSong was skipped by the pages and deleted")
		assertTrue(server.count("getAlbum") <= 2, "refetched ${server.count("getAlbum")} albums")
	}

	@Test
	fun songsReturnedByTwoPagesAreStoredOnce() = withLibrary(
		FakeSubsonicServer.library(albumCount = 120, songsPerAlbum = 10)
	) {
		server.intercept = { request ->
			if (request.endpoint == "search3" && request.params["songOffset"] == "500") {
				server.intercept = { null }
				server.albums = listOf(
					FakeAlbum(id = "new", name = "New", songs = listOf(FakeSong("new-1")))
				) + server.albums
			}
			null
		}

		dbRepository.syncEverything().getOrThrow()

		assertEquals(1200, songIds().size)
		assertEquals(0, server.count("getAlbum"))
	}

	@Test
	fun anAlbumMissingFromTheSummariesIsFetchedInsteadOfDeleted() = withLibrary(
		FakeSubsonicServer.library(albumCount = 20, songsPerAlbum = 5)
	) {
		dbRepository.syncEverything().getOrThrow()
		val library = server.albums
		server.albums = library.drop(1)
		server.intercept = { request ->
			if (request.endpoint == "search3") server.albums = library
			null
		}

		dbRepository.syncEverything().getOrThrow()

		assertMirrorsServer()
		assertEquals(1, server.count("getAlbum"))
	}

	@Test
	fun albumsAndSongsRemovedFromTheServerAreDeleted() = withLibrary(
		FakeSubsonicServer.library(albumCount = 20, songsPerAlbum = 5)
	) {
		dbRepository.syncEverything().getOrThrow()
		server.albums = server.albums.drop(3)

		dbRepository.syncEverything().getOrThrow()

		assertMirrorsServer()
	}

	@Test
	fun bulkAndPerAlbumSyncStoreTheSameRows() {
		val library = FakeSubsonicServer.library(albumCount = 60, songsPerAlbum = 10)

		withLibrary(library) {
			dbRepository.syncEverything().getOrThrow()
			val bulkAlbums = library.map { database.albumDao().getAlbumEntityById(it.id) }
			val bulkSongs = library.flatMap { album ->
				album.songs.map { database.songDao().getSongById(it.id) }
			}
			assertEquals(0, server.count("getAlbum"))

			dbRepository.removeEverything().getOrThrow()
			failBulk()
			dbRepository.syncEverything().getOrThrow()

			assertEquals(60, server.count("getAlbum"))
			assertEquals(bulkAlbums, library.map { database.albumDao().getAlbumEntityById(it.id) })
			assertEquals(
				bulkSongs,
				library.flatMap { album ->
					album.songs.map { database.songDao().getSongById(it.id) }
				}
			)
			assertTrue(bulkSongs.any { it?.starredAt != null && it.userRating != null })
			assertTrue(bulkAlbums.any { it?.starredAt != null })
			assertTrue(bulkAlbums.any { it != null && it.playCount > 0 })
			bulkSongs.forEach(::assertNotNull)
		}
	}
}
