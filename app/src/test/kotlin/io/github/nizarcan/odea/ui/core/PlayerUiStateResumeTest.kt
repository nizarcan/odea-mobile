/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.core

import io.github.nizarcan.odea.domain.model.DomainExplicitStatus
import io.github.nizarcan.odea.domain.model.DomainSong
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

class PlayerUiStateResumeTest {
	private fun song(id: String, explicit: DomainExplicitStatus = DomainExplicitStatus.Unknown) =
		QueueSong(
			id = id,
			title = id,
			artistName = "Artist",
			albumTitle = "Album",
			albumId = "album",
			artists = emptyList(),
			albumArtists = emptyList(),
			duration = 5.minutes,
			coverArtId = null,
			filePath = null,
			year = null,
			playCount = 0,
			isExternal = false,
			explicitStatus = explicit,
			replayGain = null
		)

	private fun domainSong(id: String) = DomainSong(
		id = id,
		title = id,
		artistName = "Artist",
		artistId = "",
		albumTitle = "Album",
		albumId = "album",
		parentId = null,
		comment = null,
		trackNumber = null,
		discNumber = null,
		isrc = emptyList(),
		year = null,
		genre = null,
		genres = emptyList(),
		moods = emptyList(),
		duration = 5.minutes,
		bpm = null,
		contributors = emptyList(),
		playCount = 0,
		userRating = null,
		averageRating = null,
		bitRate = null,
		bitDepth = null,
		sampleRate = null,
		audioChannelCount = null,
		replayGain = null,
		fileSize = 0,
		fileExtension = null,
		mimeType = null,
		filePath = null,
		starredAt = null,
		coverArtId = null,
		musicBrainzId = null,
		explicitStatus = DomainExplicitStatus.Unknown,
		artists = emptyList(),
		albumArtists = emptyList(),
		isExternal = false
	)

	@Test
	fun resumeUsesSavedIndexWhenItStillMatchesTheCurrentSong() {
		val queue = listOf(song("a"), song("b"), song("c"))
		val state = PlayerUiState(
			queue = queue,
			currentSong = domainSong("b"),
			currentIndex = 1
		)

		assertEquals(1, state.resolveResumeIndex(queue))
	}

	@Test
	fun resumeFindsCurrentSongAfterQueueWasFiltered() {
		val queue = listOf(song("a"), song("b"), song("c"))
		val filtered = queue.filter { it.id != "a" }
		val state = PlayerUiState(
			queue = queue,
			currentSong = domainSong("c"),
			currentIndex = 2
		)

		assertEquals(1, state.resolveResumeIndex(filtered))
	}

	@Test
	fun resumeFallsBackToStartWhenCurrentSongIsMissing() {
		val queue = listOf(song("a"), song("b"))
		val state = PlayerUiState(
			queue = queue,
			currentSong = domainSong("missing"),
			currentIndex = 1
		)

		assertEquals(0, state.resolveResumeIndex(queue))
	}

	@Test
	fun resumePrefersExactPositionOverLegacyProgress() {
		val queue = listOf(song("a"), song("b"))
		val state = PlayerUiState(
			queue = queue,
			currentSong = domainSong("b"),
			currentIndex = 1,
			progress = 0.1f,
			positionMs = 123_456L
		)

		assertEquals(1, state.resolveResumeIndex(queue))
		assertEquals(123_456L, state.resolveResumePositionMs(queue, 1))
	}

	@Test
	fun resumeFallsBackToLegacyProgressWithoutExactPosition() {
		val queue = listOf(song("a"))
		val state = PlayerUiState(
			queue = queue,
			currentSong = domainSong("a"),
			currentIndex = 0,
			progress = 0.5f
		)

		assertEquals(150_000L, state.resolveResumePositionMs(queue, 0))
	}

	@Test
	fun resumeDoesNotApplyPositionFromAnotherSong() {
		val queue = listOf(song("a"), song("b"))
		val state = PlayerUiState(
			queue = queue,
			currentSong = domainSong("b"),
			currentIndex = 1,
			progress = 0.5f,
			positionMs = 200_000L
		)

		assertEquals(0L, state.resolveResumePositionMs(queue, 0))
	}

	@Test
	fun resumeClampsExactPositionToSongDuration() {
		val queue = listOf(song("a"))
		val state = PlayerUiState(
			queue = queue,
			currentSong = domainSong("a"),
			currentIndex = 0,
			positionMs = 999_000L
		)

		assertEquals(5.minutes.inWholeMilliseconds, state.resolveResumePositionMs(queue, 0))
	}

	@Test
	fun resumeUsesSavedIndexAndPositionWhenCurrentSongIsMissingFromOldState() {
		val queue = listOf(song("a"), song("b"))
		val state = PlayerUiState(
			queue = queue,
			currentSong = null,
			currentIndex = 1,
			progress = 0.2f,
			positionMs = 60_000L
		)

		assertEquals(1, state.resolveResumeIndex(queue))
		assertEquals(60_000L, state.resolveResumePositionMs(queue, 1))
	}
}
