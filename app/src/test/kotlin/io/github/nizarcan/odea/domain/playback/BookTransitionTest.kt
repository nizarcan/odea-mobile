/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.playback

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class BookTransitionTest {
	private val album = "album"
	private val otherAlbum = "other-album"
	private val tracks = listOf(10.minutes, 20.minutes, 5.minutes)
	private val lastTrackIndex = tracks.lastIndex

	@Test
	fun autoAdvanceBetweenTracksKeepsTheBook() {
		val decision = decideBookTransition(
			previousAlbumId = album,
			previousTrackDurations = tracks,
			previousTrackIndex = 0,
			previousPositionInTrack = 10.minutes,
			newAlbumId = album,
			reason = BookTransitionReason.AUTO_ADVANCE
		)

		assertTrue(decision.keepBook)
		assertFalse(decision.closePrevious)
		assertFalse(decision.finishPrevious)
		assertNull(decision.beginAlbumId)
	}

	@Test
	fun autoAdvanceIntoTheLastTrackDoesNotFinishTheBook() {
		val decision = decideBookTransition(
			previousAlbumId = album,
			previousTrackDurations = tracks,
			previousTrackIndex = 1,
			previousPositionInTrack = 20.minutes,
			newAlbumId = album,
			reason = BookTransitionReason.AUTO_ADVANCE
		)

		assertTrue(decision.keepBook)
		assertFalse(decision.closePrevious)
		assertFalse(decision.finishPrevious)
	}

	@Test
	fun autoAdvanceFromTheLastTrackIntoAnotherBookFinishesIt() {
		val decision = decideBookTransition(
			previousAlbumId = album,
			previousTrackDurations = tracks,
			previousTrackIndex = lastTrackIndex,
			previousPositionInTrack = 5.minutes,
			newAlbumId = otherAlbum,
			reason = BookTransitionReason.AUTO_ADVANCE
		)

		assertFalse(decision.keepBook)
		assertTrue(decision.closePrevious)
		assertTrue(decision.finishPrevious)
		assertEquals(otherAlbum, decision.beginAlbumId)
	}

	@Test
	fun skippingToAnotherBookMidBookOnlyClosesIt() {
		val decision = decideBookTransition(
			previousAlbumId = album,
			previousTrackDurations = tracks,
			previousTrackIndex = 1,
			previousPositionInTrack = 4.minutes,
			newAlbumId = otherAlbum,
			reason = BookTransitionReason.USER_SKIP
		)

		assertTrue(decision.closePrevious)
		assertFalse(decision.finishPrevious)
		assertEquals(otherAlbum, decision.beginAlbumId)
	}

	@Test
	fun skippingAwayFromTheEndOfTheLastTrackIsNotAFinish() {
		val decision = decideBookTransition(
			previousAlbumId = album,
			previousTrackDurations = tracks,
			previousTrackIndex = lastTrackIndex,
			previousPositionInTrack = 5.minutes,
			newAlbumId = otherAlbum,
			reason = BookTransitionReason.USER_SKIP
		)

		assertTrue(decision.closePrevious)
		assertFalse(decision.finishPrevious)
	}

	@Test
	fun autoAdvanceFromTheLastTrackWithoutReachingTheEndIsNotAFinish() {
		val decision = decideBookTransition(
			previousAlbumId = album,
			previousTrackDurations = tracks,
			previousTrackIndex = lastTrackIndex,
			previousPositionInTrack = 30.seconds,
			newAlbumId = otherAlbum,
			reason = BookTransitionReason.AUTO_ADVANCE
		)

		assertTrue(decision.closePrevious)
		assertFalse(decision.finishPrevious)
	}

	@Test
	fun seekingInsideTheBookKeepsTheBook() {
		val decision = decideBookTransition(
			previousAlbumId = album,
			previousTrackDurations = tracks,
			previousTrackIndex = 2,
			previousPositionInTrack = 1.minutes,
			newAlbumId = album,
			reason = BookTransitionReason.USER_SKIP
		)

		assertTrue(decision.keepBook)
		assertFalse(decision.closePrevious)
	}

	@Test
	fun replayingTheSameTrackKeepsTheBook() {
		val decision = decideBookTransition(
			previousAlbumId = album,
			previousTrackDurations = tracks,
			previousTrackIndex = 1,
			previousPositionInTrack = 20.minutes,
			newAlbumId = album,
			reason = BookTransitionReason.AUTO_ADVANCE
		)

		assertTrue(decision.keepBook)
	}

	@Test
	fun endOfQueueAtTheEndOfTheLastTrackFinishesTheBook() {
		val decision = decideBookTransition(
			previousAlbumId = album,
			previousTrackDurations = tracks,
			previousTrackIndex = lastTrackIndex,
			previousPositionInTrack = 5.minutes,
			newAlbumId = null,
			reason = BookTransitionReason.ENDED
		)

		assertTrue(decision.closePrevious)
		assertTrue(decision.finishPrevious)
		assertNull(decision.beginAlbumId)
		assertFalse(decision.keepBook)
	}

	@Test
	fun endOfQueueInTheMiddleOfTheBookOnlyClosesIt() {
		val decision = decideBookTransition(
			previousAlbumId = album,
			previousTrackDurations = tracks,
			previousTrackIndex = 1,
			previousPositionInTrack = 20.minutes,
			newAlbumId = null,
			reason = BookTransitionReason.ENDED
		)

		assertTrue(decision.closePrevious)
		assertFalse(decision.finishPrevious)
	}

	@Test
	fun queueEndedBeforeTheEndOfTheLastTrackIsNotAFinish() {
		val decision = decideBookTransition(
			previousAlbumId = album,
			previousTrackDurations = tracks,
			previousTrackIndex = lastTrackIndex,
			previousPositionInTrack = 2.minutes,
			newAlbumId = null,
			reason = BookTransitionReason.ENDED
		)

		assertTrue(decision.closePrevious)
		assertFalse(decision.finishPrevious)
	}

	@Test
	fun startingTheFirstBookOnlyBeginsIt() {
		val decision = decideBookTransition(
			previousAlbumId = null,
			previousTrackDurations = emptyList(),
			previousTrackIndex = -1,
			previousPositionInTrack = 0.seconds,
			newAlbumId = album,
			reason = BookTransitionReason.QUEUE_CHANGED
		)

		assertFalse(decision.keepBook)
		assertFalse(decision.closePrevious)
		assertFalse(decision.finishPrevious)
		assertEquals(album, decision.beginAlbumId)
	}

	@Test
	fun clearingTheQueueWithoutABookDoesNothing() {
		val decision = decideBookTransition(
			previousAlbumId = null,
			previousTrackDurations = emptyList(),
			previousTrackIndex = -1,
			previousPositionInTrack = 0.seconds,
			newAlbumId = null,
			reason = BookTransitionReason.QUEUE_CHANGED
		)

		assertFalse(decision.closePrevious)
		assertNull(decision.beginAlbumId)
	}

	@Test
	fun aSingleTrackBookFinishesAtTheEnd() {
		val single = listOf(5.minutes)
		val decision = decideBookTransition(
			previousAlbumId = album,
			previousTrackDurations = single,
			previousTrackIndex = 0,
			previousPositionInTrack = 5.minutes,
			newAlbumId = null,
			reason = BookTransitionReason.ENDED
		)

		assertTrue(decision.closePrevious)
		assertTrue(decision.finishPrevious)
	}
}
