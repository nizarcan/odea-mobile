/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.playback

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class AudiobookProgressMappingTest {
	// three tracks: 10m, 20m, 5m
	private val tracks = listOf(10.minutes, 20.minutes, 5.minutes)

	@Test
	fun mapsPositionInsideTheFirstTrack() {
		val position = mapBookPositionToTrack(tracks, 3.minutes)

		assertEquals(TrackPosition(0, 3.minutes), position)
	}

	@Test
	fun mapsPositionInsideAMiddleTrack() {
		// 10m + 4m into the second track
		val position = mapBookPositionToTrack(tracks, 14.minutes)

		assertEquals(TrackPosition(1, 4.minutes), position)
	}

	@Test
	fun mapsPositionInsideTheLastTrack() {
		val position = mapBookPositionToTrack(tracks, 32.minutes)

		assertEquals(TrackPosition(2, 2.minutes), position)
	}

	@Test
	fun boundaryPositionsGoToTheStartOfTheNextTrack() {
		assertEquals(TrackPosition(1, 0.seconds), mapBookPositionToTrack(tracks, 10.minutes))
		assertEquals(TrackPosition(2, 0.seconds), mapBookPositionToTrack(tracks, 30.minutes))
	}

	@Test
	fun positionsAtOrBeyondTheEndResolveToTheEndOfTheLastTrack() {
		assertEquals(TrackPosition(2, 5.minutes), mapBookPositionToTrack(tracks, 35.minutes))
		assertEquals(TrackPosition(2, 5.minutes), mapBookPositionToTrack(tracks, 90.minutes))
	}

	@Test
	fun negativePositionsResolveToTheStart() {
		assertEquals(TrackPosition(0, 0.seconds), mapBookPositionToTrack(tracks, (-5).minutes))
	}

	@Test
	fun emptyBooksHaveNoPosition() {
		assertNull(mapBookPositionToTrack(emptyList(), 1.minutes))
	}

	@Test
	fun zeroLengthTracksDoNotBreakTheMapping() {
		val withEmpty = listOf(0.seconds, 10.minutes)

		assertEquals(TrackPosition(1, 2.minutes), mapBookPositionToTrack(withEmpty, 2.minutes))
	}

	@Test
	fun mapsTrackPositionBackToBookPosition() {
		assertEquals(0.seconds, mapTrackPositionToBook(tracks, 0, 0.seconds))
		assertEquals(12.minutes, mapTrackPositionToBook(tracks, 1, 2.minutes))
		assertEquals(32.minutes, mapTrackPositionToBook(tracks, 2, 2.minutes))
	}

	@Test
	fun trackPositionIsClampedToTheTrack() {
		assertEquals(10.minutes, mapTrackPositionToBook(tracks, 0, 15.minutes))
		assertEquals(10.minutes, mapTrackPositionToBook(tracks, 1, (-1).minutes))
		assertEquals(31.minutes, mapTrackPositionToBook(tracks, 99, 1.minutes))
	}

	@Test
	fun roundTripsMultiTrackPositions() {
		for (position in listOf(0.seconds, 9.minutes, 10.minutes, 14.minutes, 29.minutes, 34.minutes)) {
			val mapped = mapBookPositionToTrack(tracks, position)
			if (mapped == null) continue

			assertEquals(
				position,
				mapTrackPositionToBook(tracks, mapped.trackIndex, mapped.offsetInTrack),
				"round trip failed for $position"
			)
		}
	}
}
