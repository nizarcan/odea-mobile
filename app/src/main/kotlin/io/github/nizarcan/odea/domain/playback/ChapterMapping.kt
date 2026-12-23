/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.playback

import io.github.nizarcan.odea.domain.model.DomainChapter
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** A track of an audiobook, used to translate between book and file level positions. */
data class AudiobookTrack(
	val songId: String,
	val duration: Duration
)

/**
 * Whether next/previous should navigate chapters: only audiobooks that actually have chapters.
 * Books without chapters keep the regular track navigation.
 */
fun usesChapterNavigation(isBook: Boolean, chapters: List<DomainChapter>): Boolean =
	isBook && chapters.isNotEmpty()

/**
 * Index of the chapter that contains [position] (book level seconds). Positions before the first
 * chapter start resolve to the first chapter, positions after the last chapter resolve to the last
 * one. Returns -1 when there are no chapters.
 */
fun chapterIndexAt(chapters: List<DomainChapter>, position: Duration): Int {
	if (chapters.isEmpty()) return -1
	if (position < chapters[0].start) return 0

	var low = 0
	var high = chapters.lastIndex
	var result = 0
	while (low <= high) {
		val mid = (low + high) ushr 1
		if (chapters[mid].start <= position) {
			result = mid
			low = mid + 1
		} else {
			high = mid - 1
		}
	}
	return result
}

/**
 * Chapter to jump to for the "previous chapter" action: restarts the current chapter unless the
 * listener is within [restartThreshold] of its start, in which case the previous chapter is used.
 */
fun previousChapterIndex(
	chapters: List<DomainChapter>,
	position: Duration,
	restartThreshold: Duration = 3.seconds
): Int {
	val current = chapterIndexAt(chapters, position)
	if (current < 0) return -1

	val withinCurrent = position - chapters[current].start
	return if (withinCurrent > restartThreshold) current else (current - 1).coerceAtLeast(0)
}

/**
 * Chapter to jump to for the "next chapter" action, or -1 when already on the last chapter (there
 * is nowhere to go, so the action is a no-op instead of restarting the last chapter).
 */
fun nextChapterIndex(chapters: List<DomainChapter>, position: Duration): Int {
	val current = chapterIndexAt(chapters, position)
	if (current < 0) return -1
	if (current >= chapters.lastIndex) return -1

	return current + 1
}

/**
 * Book level position of [positionInSong] inside [currentSongId].
 */
fun bookPositionFor(
	tracks: List<AudiobookTrack>,
	currentSongId: String,
	positionInSong: Duration
): Duration? {
	val index = tracks.indexOfFirst { it.songId == currentSongId }
	if (index < 0) return null

	return mapTrackPositionToBook(
		trackDurations = tracks.map { it.duration },
		trackIndex = index,
		offsetInTrack = positionInSong
	)
}
