/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf

import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import io.github.nizarcan.odea.domain.model.DomainAlbumListType
import io.github.nizarcan.odea.domain.model.ListeningDeviceInfo
import io.github.nizarcan.odea.domain.server.ServerCredentials
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URI
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/**
 * Live test against a real Audiobookshelf server. Skipped unless [ENV_URL], [ENV_USER] and
 * [ENV_PASS] are set, e.g.
 *
 * `ABS_URL=https://ab.example.com ABS_USER=agent ABS_PASS=secret ./gradlew :core:server:testDebugUnitTest`
 *
 * Audiobookshelf rate limits `/login` (40 requests / 10 minutes), so the credentials are obtained
 * once per test class and shared by all tests.
 */
class AudiobookshelfMusicServerLiveTest {
	private val atomicHabitsId = "72abb7cf-9e9e-4084-9297-0dd0bcd1a53b"
	private val multiTrackFallbackId = "75952b65-0576-4464-b91c-8294dd9abc08"

	@Before
	fun requireTestServer() {
		assumeTrue(
			"Set $ENV_URL, $ENV_USER and $ENV_PASS to run the Audiobookshelf live tests",
			baseUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()
		)
	}

	private fun createServer(
		credentials: ServerCredentials.Audiobookshelf = sharedCredentials
	) = AudiobookshelfMusicServer(
		baseUrl = baseUrl,
		engine = OkHttp.create(),
		credentials = credentials
	)

	@Test
	fun loginReturnsUsableCredentialsAndServerInfo() = runBlocking {
		val credentials = sharedCredentials
		assertTrue(credentials.accessToken.isNotBlank(), "access token should be present")
		assertTrue(credentials.refreshToken.isNotBlank(), "refresh token should be present")
		assertTrue(credentials.userId.isNotBlank(), "user id should be present")
		assertEquals(username, credentials.username)

		val server = createServer(credentials)

		val ping = server.ping()
		assertEquals("audiobookshelf", ping.type)

		val info = server.serverInfo()
		assertEquals("audiobookshelf", info.type)
		assertNotNull(info.serverVersion, "server version should be reported")

		val user = server.currentUser()
		assertEquals(username, user.username)
	}

	@Test
	fun albumsPageCorrectlyAndDoNotOverlap() = runBlocking {
		val server = createServer()

		val firstPage = server.getAlbums(DomainAlbumListType.AlphabeticalByName, size = 20, offset = 0)
		assertTrue(firstPage.isNotEmpty(), "the book library should not be empty")

		val secondPage = server.getAlbums(DomainAlbumListType.AlphabeticalByName, size = 20, offset = 20)
		assertTrue(secondPage.isNotEmpty(), "the second page should not be empty")

		val overlap = firstPage.map { it.id }.intersect(secondPage.map { it.id }.toSet())
		assertTrue(overlap.isEmpty(), "pages must not overlap, found $overlap")

		// ABS pages by index, so unaligned offsets must be sliced out of the pages
		val reference = server.getAlbums(DomainAlbumListType.AlphabeticalByName, size = 40, offset = 0)
		val slice = server.getAlbums(DomainAlbumListType.AlphabeticalByName, size = 5, offset = 3)
		assertEquals(5, slice.size, "unaligned offset should still return a full slice")
		assertEquals(reference.drop(3).take(5).map { it.id }, slice.map { it.id })

		assertTrue(server.getArtists().isNotEmpty(), "authors should be synced as artists")
	}

	@Test
	fun genresHaveAlbumCountsAndCovers() = runBlocking {
		val server = createServer()

		val genres = server.getGenres()
		assertTrue(genres.isNotEmpty(), "genres should be reported")
		assertTrue(
			genres.all { it.albumCount > 0 },
			"every genre should have an album count, got ${genres.map { it.name to it.albumCount }}"
		)
		assertTrue(
			genres.any { it.coverArtIds.isNotEmpty() },
			"at least one genre should expose cover art ids"
		)
	}

	@Test
	fun recentOnlyReturnsBooksInProgress() = runBlocking {
		val server = createServer()

		// the test user has no listening progress, so this must be empty and definitely not the
		// whole library
		val recent = server.getAlbums(DomainAlbumListType.Recent, size = 20, offset = 0)
		assertTrue(recent.isEmpty(), "books the user never played must not show up as recent: $recent")
	}

	@Test
	fun singleFileBookMapsToOneSongAndStreamsWithRangeSupport() = runBlocking {
		val server = createServer()

		val album = server.getAlbum(atomicHabitsId)
		assertEquals(atomicHabitsId, album.id)
		assertTrue(album.name?.contains("Atomic Habits") == true, "unexpected title ${album.name}")
		assertEquals(1, album.songs.size, "single m4b book should map to one song")
		assertEquals(1, album.songCount)

		val duration = assertNotNull(album.duration)
		assertTrue(
			duration in (5.hours)..(6.hours),
			"expected roughly 5.6 hours, got $duration"
		)

		assertTrue(album.chapters.isNotEmpty(), "the book should expose its chapters")
		assertEquals("Opening Credits", album.chapters.first().title)
		assertEquals(kotlin.time.Duration.ZERO, album.chapters.first().start)

		val song = album.songs.single()
		val songId = parseSongId(song.id)
		assertNotNull(songId, "song id must be '<itemId>~<ino>'")
		assertEquals(atomicHabitsId, songId.itemId)
		assertTrue(songId.ino.isNotBlank())

		val fetchedSong = server.getSong(song.id)
		assertEquals(song.id, fetchedSong.id)

		val streamUrl = server.getPlaybackStreamUrl(song.id)
		assertTrue(streamUrl.contains("/api/items/$atomicHabitsId/file/"))
		assertTrue(streamUrl.contains("token="), "stream url must embed an access token")
		assertRangeRequestIsPartial(streamUrl)

		val notes = server.getAlbumInfo(atomicHabitsId).notes
		assertTrue(!notes.isNullOrBlank(), "book description should be exposed as album notes")

		val cover = server.getCoverArt(atomicHabitsId, size = "4096")
		assertTrue(cover.isNotEmpty(), "cover art should be downloadable")
		assertTrue(server.getCoverArtUrl(atomicHabitsId, "4096").endsWith("?width=1024"))
	}

	@Test
	fun multiFileBookMapsEveryTrackToASong() = runBlocking {
		val server = createServer()

		val multiTrackSummary = server
			.getAlbums(DomainAlbumListType.AlphabeticalByName, size = 100, offset = 0)
			.firstOrNull { it.songCount > 1 }

		val album = if (multiTrackSummary != null) {
			server.getAlbum(multiTrackSummary.id)
		} else {
			runCatching { server.getAlbum(multiTrackFallbackId) }.getOrNull()
		}

		assumeTrue("No multi-track book available on this server", album != null)
		requireNotNull(album)

		assertTrue(album.songs.size > 1, "multi-file book should map to multiple songs")
		assertEquals(album.songCount, album.songs.size)
		assertEquals(album.songs.size, album.songs.map { it.id }.distinct().size)
		assertTrue(album.songs.all { it.albumId == album.id })
		assertTrue(album.songs.all { it.duration.inWholeSeconds > 0 })
		assertTrue(
			album.songs.none { it.title.hasAudioFileExtension() },
			"track titles must not include file extensions: ${album.songs.map { it.title }}"
		)
	}

	@Test
	fun progressAndListeningSessionsRoundTrip() = runBlocking {
		val server = createServer()
		val duration = 20_132.seconds
		val deviceInfo = ListeningDeviceInfo(
			clientName = "Odea",
			clientVersion = "live-test",
			deviceId = "odea-live-test",
			manufacturer = "Odea",
			model = "LiveTest"
		)

		// the account must be left exactly as it was found
		server.deleteProgressForTest(atomicHabitsId)

		try {
			assertNull(server.getProgress(atomicHabitsId), "book should have no progress yet")

			server.updateProgress(atomicHabitsId, 120.seconds, duration, isFinished = false)
			val afterUpdate = assertNotNull(server.getProgress(atomicHabitsId))
			assertNear(afterUpdate.currentTime, 120.seconds)
			assertFalse(afterUpdate.isFinished)

			val session = server.startListeningSession(atomicHabitsId, deviceInfo)
			assertTrue(session.id.isNotBlank(), "a playback session id is required")

			server.syncListeningSession(
				sessionId = session.id,
				currentTime = 300.seconds,
				timeListened = 30.seconds,
				duration = duration
			)
			val afterSync = assertNotNull(server.getProgress(atomicHabitsId))
			assertNear(afterSync.currentTime, 300.seconds)

			server.syncListeningSession(
				sessionId = session.id,
				currentTime = 600.seconds,
				timeListened = 10.seconds,
				duration = duration
			)
			server.closeListeningSession(
				sessionId = session.id,
				currentTime = 610.seconds,
				timeListened = 10.seconds
			)
			val afterClose = assertNotNull(server.getProgress(atomicHabitsId))
			assertNear(afterClose.currentTime, 610.seconds)
			assertFalse(afterClose.isFinished)

			server.updateProgress(atomicHabitsId, duration, duration, isFinished = true)
			val finished = assertNotNull(server.getProgress(atomicHabitsId))
			assertTrue(finished.isFinished, "the book should be marked finished")

			val all = server.getAllProgress()
			assertTrue(
				all.any { it.albumId == atomicHabitsId && it.isFinished },
				"getAllProgress should include the finished book"
			)
		} finally {
			server.deleteProgressForTest(atomicHabitsId)
		}

		assertNull(server.getProgress(atomicHabitsId), "progress should be cleaned up")
	}

	@Test
	fun searchFindsBooksAndAuthors() = runBlocking {
		val server = createServer()

		val result = server.search("habits")
		assertTrue(
			result.albums.any { it.name?.contains("Habits", ignoreCase = true) == true },
			"expected Atomic Habits in ${result.albums.map { it.name }}"
		)
	}

	@Test
	fun forcedRefreshRotatesTokensAndInvokesCallback() = runBlocking {
		val credentials = sharedCredentials
		val server = createServer(credentials)

		var refreshedAccessToken: String? = null
		var refreshedRefreshToken: String? = null
		server.onTokensRefreshed = { accessToken, refreshToken ->
			refreshedAccessToken = accessToken
			refreshedRefreshToken = refreshToken
		}

		val newAccessToken = server.forceTokenRefreshForTest()

		assertTrue(newAccessToken.isNotBlank())
		assertTrue(newAccessToken != credentials.accessToken, "a refresh should mint a new access token")
		assertEquals(newAccessToken, refreshedAccessToken)
		assertTrue(!refreshedRefreshToken.isNullOrBlank(), "the rotated refresh token must be reported")

		// the refreshed token must still be usable
		assertEquals("audiobookshelf", server.serverInfo().type)
		assertTrue(server.getArtists().isNotEmpty())
	}

	private fun assertNear(actual: kotlin.time.Duration, expected: kotlin.time.Duration) {
		val deltaSeconds = abs(actual.inWholeSeconds - expected.inWholeSeconds)
		assertTrue(
			deltaSeconds <= 2,
			"expected a position near $expected, got $actual (${deltaSeconds}s difference)"
		)
	}

	private fun String.hasAudioFileExtension(): Boolean {
		val separator = lastIndexOf('.')
		if (separator <= 0) return false
		return substring(separator + 1).lowercase() in AUDIO_EXTENSIONS
	}

	private fun assertRangeRequestIsPartial(url: String) {
		val connection = URI.create(url).toURL().openConnection() as HttpURLConnection
		try {
			connection.setRequestProperty("Range", "bytes=0-100")
			connection.connectTimeout = 15_000
			connection.readTimeout = 15_000

			assertEquals(
				HttpURLConnection.HTTP_PARTIAL,
				connection.responseCode,
				"stream endpoint should answer range requests with 206"
			)
			assertTrue(connection.inputStream.use { it.readBytes() }.isNotEmpty())
		} finally {
			connection.disconnect()
		}
	}

	private companion object {
		const val ENV_URL = "ABS_URL"
		const val ENV_USER = "ABS_USER"
		const val ENV_PASS = "ABS_PASS"

		val AUDIO_EXTENSIONS = setOf(
			"mp3", "mp2", "m4a", "m4b", "mp4", "aac", "ogg", "oga", "opus",
			"flac", "wav", "wma", "aiff", "aif"
		)

		val baseUrl: String = System.getenv(ENV_URL).orEmpty()
		val username: String = System.getenv(ENV_USER).orEmpty()
		val password: String = System.getenv(ENV_PASS).orEmpty()

		/**
		 * One login per test class (ABS rate limits logins); shared across every test method.
		 */
		val sharedCredentials: ServerCredentials.Audiobookshelf by lazy {
			runBlocking {
				authenticateAudiobookshelf(
					baseUrl = baseUrl,
					engine = OkHttp.create(),
					username = username,
					password = password
				)
			}
		}
	}
}
