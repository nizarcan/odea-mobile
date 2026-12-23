/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.repository

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerializationException
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.domain.model.DomainPlaylistListType
import io.github.nizarcan.odea.domain.server.MusicServer
import io.github.nizarcan.odea.testing.FakeSubsonicServer
import io.github.nizarcan.odea.testing.FakeSubsonicServer.FakePlaylist
import io.github.nizarcan.odea.testing.SyncTestEnvironment
import org.junit.Test
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaylistSyncTest {
	private val server = FakeSubsonicServer().apply {
		albums = FakeSubsonicServer.library(albumCount = 20, songsPerAlbum = 5)
		playlists = (1..12).map { index ->
			FakePlaylist(
				id = "playlist-$index",
				name = "Playlist $index",
				songIds = albums[index].songs.map { it.id } + "only-in-playlist-$index"
			)
		}
	}

	private fun withEnvironment(
		musicServer: MusicServer? = null,
		block: suspend CoroutineScope.(SyncTestEnvironment) -> Unit
	) = SyncTestEnvironment(server, musicServer = musicServer).use { environment ->
		runBlocking { withTimeout(30_000) { block(environment) } }
	}

	private fun fetchedPlaylists() = server.requests
		.filter { it.endpoint == "getPlaylist" }
		.map { it.params.getValue("id") }

	private fun change(id: String, transform: (FakePlaylist) -> FakePlaylist) {
		server.playlists = server.playlists.map { if (it.id == id) transform(it) else it }
	}

	private suspend fun SyncTestEnvironment.sync() {
		server.resetRequests()
		dbRepository.syncEverything().getOrThrow()
	}

	private suspend fun SyncTestEnvironment.assertPlaylistsMirrorServer() {
		server.playlists.forEach { playlist ->
			assertEquals(
				playlist.songIds,
				database.playlistDao().getPlaylistSongs(playlist.id, 1_000, 0).map { it.songId }
			)
		}
	}

	@Test
	fun unchangedPlaylistsAreNotFetchedAgainAndKeepTheirSongs() = withEnvironment { environment ->
		environment.sync()
		assertEquals(12, fetchedPlaylists().size)
		val firstRequests = server.requests.size

		environment.sync()

		assertEquals(emptyList(), fetchedPlaylists())
		assertEquals(firstRequests - 12, server.requests.size)
		environment.assertPlaylistsMirrorServer()
	}

	@Test
	fun onlyTheChangedPlaylistIsFetched() = withEnvironment { environment ->
		environment.sync()
		change("playlist-3") { it.copy(songIds = it.songIds.reversed(), revision = 5) }

		environment.sync()

		assertEquals(listOf("playlist-3"), fetchedPlaylists())
		environment.assertPlaylistsMirrorServer()
	}

	@Test
	fun aDifferentSongCountIsAChangeToo() = withEnvironment { environment ->
		environment.sync()
		change("playlist-3") {
			it.copy(songIds = it.songIds.dropLast(1), reportedSongCount = it.songIds.size - 1)
		}

		environment.sync()

		assertEquals(listOf("playlist-3"), fetchedPlaylists())
	}

	@Test
	fun aPlaylistWhoseSongsFailedIsFetchedNextTime() = withEnvironment { environment ->
		environment.sync()
		change("playlist-3") { it.copy(songIds = it.songIds.drop(1), revision = 5) }
		server.intercept = { request ->
			if (request.endpoint == "getPlaylist") FakeSubsonicServer.error(0, "try later") else null
		}
		assertTrue(environment.dbRepository.syncEverything().isFailure)

		server.intercept = { null }
		environment.sync()

		assertEquals(listOf("playlist-3"), fetchedPlaylists())
		environment.assertPlaylistsMirrorServer()
	}

	@Test
	fun aPlaylistThatCouldNotBeReadIsFetchedNextTime() = withEnvironment { base ->
		var isReadable = false
		val api = base.sessionManager.api
		val unreadable = object : MusicServer by api {
			override suspend fun getPlaylist(id: String): DomainPlaylist {
				if (id == "playlist-3" && !isReadable) throw SerializationException("unexpected value")
				return api.getPlaylist(id)
			}
		}
		SyncTestEnvironment(server, musicServer = unreadable).use { environment ->
			environment.sync()

			isReadable = true
			environment.sync()

			assertEquals(listOf("playlist-3"), fetchedPlaylists())
			environment.assertPlaylistsMirrorServer()
		}
	}

	@Test
	fun aPlaylistWithMissingLocalSongsIsFetched() = withEnvironment { environment ->
		environment.sync()
		environment.database.songDao().deleteSong("only-in-playlist-3")

		environment.sync()

		assertEquals(listOf("playlist-3"), fetchedPlaylists())
		environment.assertPlaylistsMirrorServer()
	}

	@Test
	fun songsTheServerCountsButDoesNotReturnDoNotCauseFetches() = withEnvironment { environment ->
		change("playlist-3") { it.copy(reportedSongCount = it.songIds.size + 2) }
		environment.sync()

		environment.sync()

		assertEquals(emptyList(), fetchedPlaylists())
	}

	@Test
	fun smartPlaylistsAreAlwaysFetched() = withEnvironment { environment ->
		change("playlist-3") { it.copy(validUntil = Instant.parse("2020-01-01T00:00:00Z")) }
		environment.sync()

		environment.sync()

		assertEquals(listOf("playlist-3"), fetchedPlaylists())
	}

	@Test
	fun serversWithoutAModificationDateAreAlwaysFetched() = withEnvironment { base ->
		val epoch = kotlin.time.Instant.fromEpochMilliseconds(0)
		val api = base.sessionManager.api
		val undated = object : MusicServer by api {
			override suspend fun getPlaylists(): List<DomainPlaylist> =
				api.getPlaylists().map { it.copy(modifiedAt = epoch) }

			override suspend fun getPlaylist(id: String): DomainPlaylist =
				api.getPlaylist(id).copy(modifiedAt = epoch)
		}
		SyncTestEnvironment(server, musicServer = undated).use { environment ->
			environment.sync()
			environment.sync()
			assertEquals(12, fetchedPlaylists().size)
		}
	}

	@Test
	fun aWipedDatabaseIsFilledAgain() = withEnvironment { environment ->
		environment.sync()
		environment.dbRepository.removeEverything().getOrThrow()

		environment.sync()

		assertEquals(12, fetchedPlaylists().size)
		environment.assertPlaylistsMirrorServer()
	}

	@Test
	fun aManualSyncFetchesEveryPlaylist() = withEnvironment { environment ->
		environment.sync()
		server.resetRequests()

		environment.syncCoordinator.runManually().getOrThrow()
		assertEquals(12, fetchedPlaylists().size)

		server.resetRequests()
		environment.syncCoordinator.run(force = true).getOrThrow()
		assertEquals(emptyList(), fetchedPlaylists())
	}

	@Test
	fun aManualSyncThatJoinsARunningOneStillFetchesEveryPlaylist() = withEnvironment { environment ->
		environment.sync()
		server.resetRequests()
		val reachedAlbums = CompletableDeferred<Unit>()
		val gate = CompletableDeferred<Unit>()
		server.intercept = { request ->
			if (request.endpoint == "getAlbumList2") {
				reachedAlbums.complete(Unit)
				gate.await()
			}
			null
		}

		val refresh = async { environment.syncCoordinator.run(force = true) }
		reachedAlbums.await()
		val manual = async(start = CoroutineStart.UNDISPATCHED) {
			environment.syncCoordinator.runManually()
		}
		gate.complete(Unit)
		refresh.await().getOrThrow()
		manual.await().getOrThrow()

		assertEquals(12, fetchedPlaylists().size)
		assertEquals(1, server.count("getAlbumList2"))
	}

	@Test
	fun refreshingThePlaylistScreenOnlyFetchesChanges() = withEnvironment { environment ->
		environment.sync()
		server.resetRequests()
		val repository = PlaylistRepository(
			environment.database.playlistDao(),
			environment.dbRepository,
			environment.syncCoordinator,
			environment.playlistVisibility
		)
		change("playlist-3") { it.copy(songIds = it.songIds.drop(1), revision = 5) }

		repository.getPlaylists(true, DomainPlaylistListType.Name, reversed = false)

		assertEquals(1, server.count("getPlaylists"))
		assertEquals(listOf("playlist-3"), fetchedPlaylists())
	}

	@Test
	fun aPlaylistRefreshedOnItsOwnScreenIsNotFetchedAgain() = withEnvironment { environment ->
		environment.sync()
		change("playlist-3") { it.copy(songIds = it.songIds.drop(1), revision = 5) }
		val database = environment.database
		CollectionRepository(
			albumDao = database.albumDao(),
			playlistDao = database.playlistDao(),
			songDao = database.songDao(),
			dbRepository = environment.dbRepository,
			sessionManager = environment.sessionManager
		).getCollection(fullRefresh = true, collectionId = "playlist-3")

		environment.sync()

		assertEquals(emptyList(), fetchedPlaylists())
		environment.assertPlaylistsMirrorServer()
	}
}
