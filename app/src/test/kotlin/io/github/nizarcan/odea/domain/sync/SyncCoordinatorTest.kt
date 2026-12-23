/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import io.github.nizarcan.odea.database.entity.SyncActionEntity
import io.github.nizarcan.odea.database.entity.SyncActionType
import io.github.nizarcan.odea.domain.model.DomainPlaylistListType
import io.github.nizarcan.odea.domain.repository.GenreRepository
import io.github.nizarcan.odea.domain.repository.PlaylistRepository
import io.github.nizarcan.odea.testing.FakeSubsonicServer
import io.github.nizarcan.odea.testing.FakeSubsonicServer.FakePlaylist
import io.github.nizarcan.odea.testing.SyncTestEnvironment
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SyncCoordinatorTest {
	private val server = FakeSubsonicServer().apply {
		albums = FakeSubsonicServer.library(albumCount = 20, songsPerAlbum = 5)
		playlists = listOf(FakePlaylist("playlist-1", "Playlist", listOf(albums[0].songs[0].id)))
	}
	private val reachedAlbums = CompletableDeferred<Unit>()
	private val gate = CompletableDeferred<Unit>()

	private fun gateAlbums() {
		server.intercept = { request ->
			if (request.endpoint == "getAlbumList2") {
				reachedAlbums.complete(Unit)
				gate.await()
			}
			null
		}
	}

	private fun withEnvironment(
		block: suspend CoroutineScope.(SyncTestEnvironment) -> Unit
	) = SyncTestEnvironment(server).use { environment ->
		runBlocking { withTimeout(30_000) { block(environment) } }
	}

	@Test
	fun twoSimultaneousRefreshesRunOneSync() = withEnvironment { environment ->
		gateAlbums()
		val albums = async { environment.syncCoordinator.run(force = true) }
		reachedAlbums.await()
		val songs = async(start = CoroutineStart.UNDISPATCHED) {
			environment.syncCoordinator.run(force = true)
		}
		gate.complete(Unit)

		assertTrue(albums.await().isSuccess)
		assertTrue(songs.await().isSuccess)
		assertEquals(1, server.count("getAlbumList2"))
		assertEquals(1, server.count("search3"))
	}

	@Test
	fun aLibraryRefreshFetchesPlaylistsAndGenresOnce() = withEnvironment { environment ->
		val database = environment.database
		val coordinator = environment.syncCoordinator
		val genres = GenreRepository(database.genreDao(), environment.dbRepository, coordinator)
		val playlists = PlaylistRepository(
			database.playlistDao(),
			environment.dbRepository,
			coordinator,
			environment.playlistVisibility
		)
		gateAlbums()

		val refreshes = listOf(
			async(start = CoroutineStart.UNDISPATCHED) { coordinator.run(force = true).getOrThrow() },
			async(start = CoroutineStart.UNDISPATCHED) {
				playlists.getPlaylists(true, DomainPlaylistListType.Name, reversed = false)
			},
			async(start = CoroutineStart.UNDISPATCHED) { genres.getGenres(true) }
		)
		gate.complete(Unit)
		refreshes.forEach { it.await() }

		assertEquals(1, server.count("getPlaylists"))
		assertEquals(1, server.count("getPlaylist"))
		assertEquals(1, server.count("getGenres"))
		assertEquals(1, server.count("getArtists"))
	}

	@Test
	fun aGenreRefreshAloneOnlyFetchesGenres() = withEnvironment { environment ->
		GenreRepository(
			environment.database.genreDao(), environment.dbRepository, environment.syncCoordinator
		).getGenres(true)

		assertEquals(listOf("getGenres"), server.requests.map { it.endpoint })
	}

	@Test
	fun aForcedRefreshFetchesAgainRightAfterASync() = withEnvironment { environment ->
		environment.syncCoordinator.run(force = true).getOrThrow()
		environment.syncCoordinator.run().getOrThrow()
		assertEquals(1, server.count("getAlbumList2"))

		environment.syncCoordinator.run(force = true).getOrThrow()

		assertEquals(2, server.count("getAlbumList2"))
	}

	@Test
	fun aRefreshRightAfterASyncSendsLocalChangesButPullsNothing() = withEnvironment { environment ->
		environment.syncCoordinator.refresh().getOrThrow()
		assertEquals(1, server.count("getAlbumList2"))
		server.resetRequests()
		environment.database.syncActionDao().enqueue(
			SyncActionEntity(actionType = SyncActionType.STAR, itemId = "song-1")
		)

		environment.syncCoordinator.refresh().getOrThrow()

		assertEquals(listOf("star"), server.requests.map { it.endpoint })
	}

	@Test
	fun aRefreshPullsAgainAfterAWhile() = withEnvironment { environment ->
		environment.syncCoordinator.refresh().getOrThrow()
		environment.accountPreferences.lastFullSyncTime -= 31_000

		environment.syncCoordinator.refresh().getOrThrow()

		assertEquals(2, server.count("getAlbumList2"))
	}

	@Test
	fun aRefreshRetriesAFailedSyncRightAway() = withEnvironment { environment ->
		server.intercept = { FakeSubsonicServer.error(0, "try later") }
		assertTrue(environment.syncCoordinator.refresh().isFailure)
		server.intercept = { null }
		server.resetRequests()

		environment.syncCoordinator.refresh().getOrThrow()

		assertEquals(1, server.count("getAlbumList2"))
	}

	@Test
	fun leavingOneScreenDoesNotCancelTheSyncOfAnother() = withEnvironment { environment ->
		gateAlbums()
		val leaving = async { environment.syncCoordinator.run(force = true) }
		reachedAlbums.await()
		val staying = async(start = CoroutineStart.UNDISPATCHED) {
			environment.syncCoordinator.run(force = true)
		}

		leaving.cancelAndJoin()
		gate.complete(Unit)

		assertTrue(staying.await().isSuccess)
		assertEquals(1, server.count("getAlbumList2"))
		assertEquals(20, environment.database.albumDao().getAlbumCount())
	}
}
