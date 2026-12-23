/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.song

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.repository.CollectionRepository
import io.github.nizarcan.odea.testing.FakeSubsonicServer
import io.github.nizarcan.odea.testing.SyncTestEnvironment
import io.github.nizarcan.odea.ui.screen.song.viewmodel.SongDetailViewModel
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OptIn(ExperimentalCoroutinesApi::class)
class SongDetailFilePathTest {
	private val server = FakeSubsonicServer().apply {
		albums = FakeSubsonicServer.library(albumCount = 1, songsPerAlbum = 1)
	}
	private val songId = server.albums.single().songs.single().id

	@Before
	fun setUp() = Dispatchers.setMain(Dispatchers.Default)

	@After
	fun tearDown() = Dispatchers.resetMain()

	private fun withDetails(block: suspend (SongDetailViewModel, localPath: String?) -> Unit) =
		SyncTestEnvironment(server).use { environment ->
			runBlocking {
				withTimeout(30_000) {
					environment.dbRepository.syncEverything().getOrThrow()
					val database = environment.database
					val repository = CollectionRepository(
						albumDao = database.albumDao(),
						playlistDao = database.playlistDao(),
						songDao = database.songDao(),
						dbRepository = environment.dbRepository,
						sessionManager = environment.sessionManager
					)
					server.resetRequests()
					block(
						SongDetailViewModel(songId, repository),
						database.songDao().getSongById(songId)?.filePath
					)
				}
			}
		}

	private fun List<Pair<Int, String?>>.path() = toMap()[R.string.info_track_path]

	@Test
	fun theLocalSongShowsBeforeTheRealPathArrives() {
		val gate = CompletableDeferred<Unit>()
		server.intercept = { request ->
			if (request.endpoint == "getSong") gate.await()
			null
		}

		withDetails { viewModel, localPath ->
			assertEquals(localPath, viewModel.info.first { it.isNotEmpty() }.path())

			gate.complete(Unit)

			val realPath = viewModel.info.first { it.path() != localPath }.path()
			assertNotEquals(null, realPath)
			assertEquals(realPath, viewModel.songState.value.data?.filePath)
		}
	}

	@Test
	fun theLocalSongStaysWhenTheServerIsUnreachable() {
		val asked = CompletableDeferred<Unit>()
		server.intercept = { request ->
			if (request.endpoint == "getSong") {
				asked.complete(Unit)
				throw IOException("offline")
			}
			null
		}

		withDetails { viewModel, localPath ->
			asked.await()
			assertEquals(localPath, viewModel.info.first { it.isNotEmpty() }.path())
			assertEquals(songId, viewModel.songState.first { it.data != null }.data?.id)
		}
	}
}
