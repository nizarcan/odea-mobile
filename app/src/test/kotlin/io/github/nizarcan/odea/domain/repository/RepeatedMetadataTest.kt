/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.repository

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import io.github.nizarcan.odea.domain.model.DomainAlbumInfo
import io.github.nizarcan.odea.domain.model.DomainArtistInfo
import io.github.nizarcan.odea.domain.server.MusicServer
import io.github.nizarcan.odea.domain.server.PlaylistCoverServer
import io.github.nizarcan.odea.testing.FakeSubsonicServer
import io.github.nizarcan.odea.testing.FakeSubsonicServer.FakePlaylist
import io.github.nizarcan.odea.testing.SyncTestEnvironment
import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RepeatedMetadataTest {
	private val server = FakeSubsonicServer().apply {
		albums = FakeSubsonicServer.library(albumCount = 5, songsPerAlbum = 3)
		playlists = listOf(
			FakePlaylist("playlist-1", "First", listOf(albums[0].songs[0].id)),
			FakePlaylist("playlist-2", "Second", listOf(albums[1].songs[0].id))
		)
	}

	private class DetailServer(delegate: MusicServer) : MusicServer by delegate, PlaylistCoverServer {
		val requests = mutableListOf<String>()
		var hasCover = false
		var isOffline = false

		private fun <T> answer(request: String, value: T): T {
			requests += request
			if (isOffline) throw IOException("offline")
			return value
		}

		override suspend fun getAlbumInfo(id: String) = answer(
			"albumInfo",
			DomainAlbumInfo(null, null, null, null, lastFmUrl = null, notes = "Notes")
		)

		override suspend fun getArtistInfo(id: String) = answer(
			"artistInfo",
			DomainArtistInfo(null, "Biography", null, null, null, null, emptyList())
		)

		override suspend fun isImageAbsent(playlistId: String) = answer("imageAbsent", !hasCover)

		override suspend fun uploadPlaylistCover(id: String, bytes: ByteArray, contentType: String?) {
			answer("upload", Unit)
			hasCover = true
		}

		override suspend fun removePlaylistCover(id: String) {
			answer("remove", Unit)
			hasCover = false
		}
	}

	private class Fixture(
		val environment: SyncTestEnvironment,
		val details: DetailServer
	) {
		val collections = environment.database.let { database ->
			CollectionRepository(
				albumDao = database.albumDao(),
				playlistDao = database.playlistDao(),
				songDao = database.songDao(),
				dbRepository = environment.dbRepository,
				sessionManager = environment.sessionManager
			)
		}
		val playlists = PlaylistRepository(
			environment.database.playlistDao(),
			environment.dbRepository,
			environment.syncCoordinator,
			environment.playlistVisibility
		)
	}

	private fun withSyncedLibrary(block: suspend Fixture.() -> Unit) =
		SyncTestEnvironment(server).use { base ->
			val details = DetailServer(base.sessionManager.api)
			SyncTestEnvironment(server, musicServer = details).use { environment ->
				runBlocking {
					withTimeout(30_000) {
						environment.dbRepository.syncEverything().getOrThrow()
						server.resetRequests()
						Fixture(environment, details).block()
					}
				}
			}
		}

	@Test
	fun openingAnAlbumAgainAsksNothingUntilItIsRefreshed() = withSyncedLibrary {
		val albumId = server.albums.first().id
		repeat(3) { assertEquals("Notes", collections.getAlbumInfo(albumId).notes) }
		assertEquals(listOf("albumInfo"), details.requests)

		collections.getCollection(fullRefresh = true, collectionId = albumId)
		collections.getAlbumInfo(albumId)

		assertEquals(listOf("albumInfo", "albumInfo"), details.requests)
	}

	@Test
	fun openingAnArtistAgainAsksNothingAndKeepsTheBiography() = withSyncedLibrary {
		val artistId = environment.database.artistDao().getAllArtistIds().first()
		environment.dbRepository.fetchArtistMetadata(artistId).getOrThrow()
		environment.dbRepository.syncArtists().getOrThrow()

		val artist = environment.dbRepository.fetchArtistMetadata(artistId).getOrThrow()

		assertEquals("Biography", artist.biography)
		assertEquals(listOf("artistInfo"), details.requests)
	}

	@Test
	fun changingACoverIsVisibleRightAway() = withSyncedLibrary {
		repeat(2) { assertTrue(collections.isPlaylistCoverAbsent("playlist-1")) }
		collections.uploadPlaylistCover("playlist-1", byteArrayOf(1), "image/png")
		repeat(2) { assertFalse(collections.isPlaylistCoverAbsent("playlist-1")) }
		collections.removePlaylistCover("playlist-1")
		repeat(2) { assertTrue(collections.isPlaylistCoverAbsent("playlist-1")) }

		assertEquals(
			listOf("imageAbsent", "upload", "imageAbsent", "remove", "imageAbsent"),
			details.requests
		)
	}

	@Test
	fun detailsThatFailedAreRequestedAgain() = withSyncedLibrary {
		val albumId = server.albums.first().id
		details.isOffline = true
		assertFails { collections.getAlbumInfo(albumId) }
		details.isOffline = false

		assertEquals("Notes", collections.getAlbumInfo(albumId).notes)
	}

	@Test
	fun theFilePathOfASongIsRequestedOnce() = withSyncedLibrary {
		val songId = server.albums.first().songs.first().id
		val path = collections.getServerFilePath(songId)
		assertEquals(path, collections.getServerFilePath(songId))
		assertEquals(1, server.count("getSong"))
	}

	@Test
	fun addingToAPlaylistOffersTheSyncedOnes() = withSyncedLibrary {
		assertEquals(
			listOf("playlist-1", "playlist-2"),
			playlists.getEditablePlaylists(fullRefresh = false).map { it.id }
		)
		assertEquals(emptyList(), server.requests)

		server.playlists += FakePlaylist("playlist-3", "Third", emptyList())
		assertEquals(
			listOf("playlist-1", "playlist-2", "playlist-3"),
			playlists.getEditablePlaylists(fullRefresh = true).map { it.id }.sorted()
		)
		assertEquals(listOf("getPlaylists"), server.requests.map { it.endpoint })
	}

	@Test
	fun addingToAPlaylistBeforeTheFirstSyncAsksTheServer() = withSyncedLibrary {
		environment.database.playlistDao().clearAllPlaylists()

		assertEquals(2, playlists.getEditablePlaylists(fullRefresh = false).size)
	}
}
