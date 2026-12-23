/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.playback

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * A position inside an audiobook, split into a track index and an offset inside that track.
 */
data class TrackPosition(
	val trackIndex: Int,
	val offsetInTrack: Duration
)

/**
 * Maps a book level position (from the start of the first track) to a track index and an offset
 * inside that track.
 *
 * Positions exactly on a track boundary resolve to the start of the next track, and positions at or
 * beyond the end of the book resolve to the end of the last track. Returns `null` for an empty book.
 */
fun mapBookPositionToTrack(trackDurations: List<Duration>, position: Duration): TrackPosition? {
	if (trackDurations.isEmpty()) return null

	var total = 0L
	for (i in trackDurations.indices) {
		total += trackDurations[i].inWholeMilliseconds.coerceAtLeast(0L)
	}
	if (total <= 0L) return TrackPosition(0, Duration.ZERO)

	val target = position.inWholeMilliseconds.coerceIn(0L, total)
	var trackStart = 0L

	for (index in trackDurations.indices) {
		val length = trackDurations[index].inWholeMilliseconds.coerceAtLeast(0L)
		val trackEnd = trackStart + length
		val isLastTrack = index == trackDurations.lastIndex

		if (target < trackEnd || isLastTrack) {
			val offset = (target - trackStart).coerceIn(0L, length)
			return TrackPosition(index, offset.milliseconds)
		}

		trackStart = trackEnd
	}

	val lastLength = trackDurations.last().inWholeMilliseconds.coerceAtLeast(0L)
	return TrackPosition(trackDurations.lastIndex, lastLength.milliseconds)
}

/**
 * Inverse of [mapBookPositionToTrack]: returns the book level position for a position inside a track.
 */
fun mapTrackPositionToBook(
	trackDurations: List<Duration>,
	trackIndex: Int,
	offsetInTrack: Duration
): Duration {
	if (trackDurations.isEmpty()) return Duration.ZERO

	val index = trackIndex.coerceIn(0, trackDurations.lastIndex)
	var positionBeforeTrack = 0L
	for (i in 0 until index) {
		positionBeforeTrack += trackDurations[i].inWholeMilliseconds
	}
	val trackLength = trackDurations[index].inWholeMilliseconds.coerceAtLeast(0L)
	val offset = offsetInTrack.inWholeMilliseconds.coerceIn(0L, trackLength)

	return (positionBeforeTrack + offset).milliseconds
}
