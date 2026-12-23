/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.playback

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

enum class BookTransitionReason {
	/** Playback advanced on its own at the end of a track. */
	AUTO_ADVANCE,

	/** The user jumped to another item (next/previous button, playlist selection, ...). */
	USER_SKIP,

	/** The queue itself was replaced. */
	QUEUE_CHANGED,

	/** Playback reached the end of the queue (no media item transition happened). */
	ENDED
}

/**
 * What a media item transition means for audiobook listening progress tracking.
 */
data class BookTransition(
	/** The new item is just another track of the currently tracked book. */
	val keepBook: Boolean,
	/** The previously tracked book must be closed (session closed, position sent). */
	val closePrevious: Boolean,
	/** The previously tracked book was played to the end and must be marked finished. */
	val finishPrevious: Boolean,
	/** Album to start tracking, or `null` when no new book starts. */
	val beginAlbumId: String?
)

/**
 * Decides what to do when the player moves from one item to another (or the queue ends).
 *
 * Consecutive tracks of the same album are one book and keep the same listening session. A book is
 * only reported as finished when the item that just ended was its **last** track *and* it actually
 * played to (near) its end on an automatic transition (or at the end of the queue) — auto-advancing
 * *into* the last track, or skipping away from a book, is not a finish.
 *
 * @param previousAlbumId album currently being tracked, if any
 * @param previousTrackDurations durations of the tracked album's tracks, in book order
 * @param previousTrackIndex index of the item that just ended inside [previousTrackDurations]
 * @param previousPositionInTrack position reached inside that item when it ended
 * @param newAlbumId album of the item that starts now (`null` when the queue ended)
 * @param reason why the transition happened
 * @param endTolerance how close to the end of the track counts as "played to the end"
 */
fun decideBookTransition(
	previousAlbumId: String?,
	previousTrackDurations: List<Duration>,
	previousTrackIndex: Int,
	previousPositionInTrack: Duration,
	newAlbumId: String?,
	reason: BookTransitionReason,
	endTolerance: Duration = 2.seconds
): BookTransition {
	val beginNew = newAlbumId?.takeIf { it.isNotBlank() }

	if (previousAlbumId == null) {
		return BookTransition(
			keepBook = false,
			closePrevious = false,
			finishPrevious = false,
			beginAlbumId = beginNew
		)
	}

	if (beginNew != null && beginNew == previousAlbumId && reason != BookTransitionReason.ENDED) {
		return BookTransition(
			keepBook = true,
			closePrevious = false,
			finishPrevious = false,
			beginAlbumId = null
		)
	}

	val wasLastTrack = previousTrackIndex >= 0 && previousTrackIndex == previousTrackDurations.lastIndex
	val trackDuration = previousTrackDurations.getOrNull(previousTrackIndex)
	val playedToEnd = trackDuration != null &&
		previousPositionInTrack >= trackDuration - endTolerance

	val finished = wasLastTrack &&
		playedToEnd &&
		(reason == BookTransitionReason.AUTO_ADVANCE || reason == BookTransitionReason.ENDED)

	return BookTransition(
		keepBook = false,
		closePrevious = true,
		finishPrevious = finished,
		beginAlbumId = beginNew
	)
}
