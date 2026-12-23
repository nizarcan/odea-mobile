/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.repository

import androidx.paging.PagingSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import io.github.nizarcan.odea.database.query.toSqlQuery
import io.github.nizarcan.odea.database.relation.PlaylistWithSongs
import io.github.nizarcan.odea.domain.manager.session.isOwnedBy
import io.github.nizarcan.odea.domain.model.DomainPlaylistListType
import io.github.nizarcan.odea.testing.FakeSubsonicServer
import io.github.nizarcan.odea.testing.FakeSubsonicServer.FakePlaylist
import io.github.nizarcan.odea.testing.SyncTestEnvironment
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaylistVisibilityTest {
	private val server = FakeSubsonicServer().apply {
		playlists = listOf(
			FakePlaylist("playlist-1", "Mix mine", emptyList()),
			FakePlaylist("playlist-2", "Mix cased", emptyList(), owner = "Tester"),
			FakePlaylist("playlist-3", "Mix other", emptyList(), owner = "someone"),
			FakePlaylist("playlist-4", "Mix unowned", emptyList(), owner = null)
		)
	}
	private val own = setOf("playlist-1", "playlist-2", "playlist-4")
	private val all = own + "playlist-3"

	private fun withSyncedPlaylists(block: suspend (SyncTestEnvironment) -> Unit) =
		SyncTestEnvironment(server).use { environment ->
			runBlocking {
				environment.dbRepository.syncPlaylists().getOrThrow()
				block(environment)
			}
		}

	private suspend fun SyncTestEnvironment.assertVisible(expected: Set<String>) {
		val dao = database.playlistDao()
		val owner = playlistVisibility.owner
		val query = DomainPlaylistListType.Name.toSqlQuery(owner = owner)
		val page = dao.getPlaylistsByQuery(query)
			.load(PagingSource.LoadParams.Refresh(null, 50, placeholdersEnabled = false))
		assertIs<PagingSource.LoadResult.Page<Int, PlaylistWithSongs>>(page)

		assertEquals(expected, page.data.map { it.playlist.playlistId }.toSet())
		assertEquals(
			expected,
			dao.getPlaylistIdsByQuery(
				DomainPlaylistListType.Random.toSqlQuery(idsOnly = true, owner = owner)
			).toSet()
		)
		assertEquals(expected, dao.getPlaylistsPage(50, 0, owner).map { it.playlistId }.toSet())
		assertEquals(expected, dao.searchPlaylistEntities("mix", 50, owner).map { it.playlistId }.toSet())
		assertEquals(expected.size, dao.observePlaylistCount(owner).first())
		assertEquals(
			expected,
			sessionManager.api.getPlaylists().filter { isOwnedBy(it.owner, owner) }.map { it.id }.toSet()
		)
	}

	@Test
	fun anAdminSeesOnlyTheirOwnPlaylistsByDefault() = withSyncedPlaylists { environment ->
		assertTrue(environment.accountPreferences.ownPlaylistsOnly)
		environment.assertVisible(own)
	}

	@Test
	fun anAdminSeesEveryPlaylistOnceTheSettingIsOffWithoutSyncingAgain() =
		withSyncedPlaylists { environment ->
			environment.accountPreferences.ownPlaylistsOnly = false

			environment.assertVisible(all)
			assertNull(environment.playlistVisibility.ownerChanges.first())
		}

	@Test
	fun playlistsSharedWithARegularUserStayVisible() {
		server.isAdmin = false
		withSyncedPlaylists { environment ->
			val visibility = environment.playlistVisibility
			assertFalse(visibility.isConfigurable(environment.sessionManager.sessionState.value))
			environment.assertVisible(all)
		}
	}
}
