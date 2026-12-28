/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.repository

import androidx.paging.PagingSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import io.github.nizarcan.odea.database.entity.AlbumEntity
import io.github.nizarcan.odea.database.entity.ArtistEntity
import io.github.nizarcan.odea.database.query.toSqlQuery
import io.github.nizarcan.odea.domain.model.DomainArtistListType
import io.github.nizarcan.odea.testing.SyncTestEnvironment
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

class RecentArtistsTest {
	private fun album(id: String, artistId: String, playedAt: Long?) = AlbumEntity(
		albumId = id,
		name = id,
		artistName = artistId,
		artistId = artistId,
		displayArtist = null,
		year = null,
		coverArtId = null,
		genre = null,
		genres = emptyList(),
		songCount = 1,
		duration = null,
		createdAt = Instant.fromEpochSeconds(0),
		starredAt = null,
		lastPlayedAt = playedAt?.let(Instant::fromEpochSeconds),
		userRating = null,
		version = null,
		musicBrainzId = null,
		isExternal = false
	)

	private fun withLibrary(block: suspend (SyncTestEnvironment) -> Unit) =
		SyncTestEnvironment().use { environment ->
			runBlocking {
				environment.database.artistDao().insertArtists(
					listOf("Zed", "beta", "Alpha", "Mid").map { ArtistEntity(artistId = it, name = it) }
				)
				environment.database.albumDao().insertAlbums(
					listOf(
						album("mid-1", "Mid", 200),
						album("zed-old", "Zed", 100),
						album("zed-new", "Zed", 300),
						album("zed-unplayed", "Zed", null),
						album("beta-1", "beta", null)
					)
				)
				block(environment)
			}
		}

	private fun SyncTestEnvironment.recentArtists() =
		database.artistDao().getArtistsByQuery(DomainArtistListType.Recent.toSqlQuery())

	private suspend fun PagingSource<Int, ArtistEntity>.names(): List<String> {
		val page = load(PagingSource.LoadParams.Refresh(null, 50, placeholdersEnabled = false))
		assertIs<PagingSource.LoadResult.Page<Int, ArtistEntity>>(page)
		return page.data.map { it.name }
	}

	@Test
	fun artistsFollowTheirLatestPlayedAlbumThenTheUnplayedOnesByName() = withLibrary { environment ->
		assertEquals(listOf("Zed", "Mid", "Alpha", "beta"), environment.recentArtists().names())
	}

	@Test
	fun playingAnAlbumMovesItsArtistToTheFront() = withLibrary { environment ->
		val source = environment.recentArtists()
		source.names()
		val invalidated = CompletableDeferred<Unit>()
		source.registerInvalidatedCallback { invalidated.complete(Unit) }

		environment.database.albumDao()
			.setAlbumLastPlayedAt("beta-1", Instant.fromEpochSeconds(400))

		withTimeout(5_000) { invalidated.await() }
		assertEquals(
			listOf("beta", "Zed", "Mid", "Alpha"),
			environment.recentArtists().names()
		)
	}
}
