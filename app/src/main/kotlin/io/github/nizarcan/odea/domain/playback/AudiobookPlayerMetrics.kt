/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.playback

import io.github.nizarcan.odea.domain.model.DomainChapter
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Fractions (0..1) of the chapter starts of a book, for drawing chapter ticks on the player's
 * whole book seek bar.
 *
 * The first and last chapter starts are not drawn (they sit on the ends of the bar), and a tick is
 * dropped when it is closer than [minSpacing] to the previously accepted one, so short chapters do
 * not turn the bar into a solid line. [minSpacing] is a fraction of the bar width, not a pixel
 * value, since only the caller knows how wide the bar is.
 */
fun chapterTickFractions(
	chapters: List<DomainChapter>,
	bookDuration: Duration,
	minSpacing: Float = 0f
): List<Float> {
	val total = bookDuration.inWholeMilliseconds
	if (total <= 0L) return emptyList()

	val accepted = mutableListOf<Float>()
	chapters
		.sortedBy { it.start }
		.forEach { chapter ->
			val fraction = chapter.start.inWholeMilliseconds.toFloat() / total
			if (fraction <= 0f || fraction >= 1f) return@forEach
			if (accepted.isNotEmpty() && fraction - accepted.last() < minSpacing) return@forEach
			accepted += fraction
		}

	return accepted
}

/** Time left inside [chapter] at [position] (book level). Never negative. */
fun timeLeftInChapter(chapter: DomainChapter, position: Duration): Duration =
	(chapter.end - position).coerceAtLeast(Duration.ZERO)

/** Time left in the whole book at [position]. Never negative. */
fun timeLeftInBook(bookDuration: Duration, position: Duration): Duration =
	(bookDuration - position).coerceAtLeast(Duration.ZERO)

/**
 * How long [remaining] takes to listen to at [speed]. Used for the "finishes in" estimate; media
 * time is divided by the playback speed.
 */
fun listeningTimeAtSpeed(remaining: Duration, speed: Float): Duration =
	if (speed <= 0f) {
		remaining
	} else {
		(remaining.inWholeMilliseconds / speed).toLong().milliseconds
	}

/** Progress (0..1) inside [chapter] at [position] (book level). */
fun chapterProgressFraction(chapter: DomainChapter, position: Duration): Float {
	val length = chapter.duration.inWholeMilliseconds
	if (length <= 0L) return 0f

	return ((position - chapter.start).inWholeMilliseconds.toFloat() / length).coerceIn(0f, 1f)
}

/** Progress (0..1) through the whole book at [position]. */
fun bookProgressFraction(bookDuration: Duration, position: Duration): Float {
	val length = bookDuration.inWholeMilliseconds
	if (length <= 0L) return 0f

	return (position.inWholeMilliseconds.toFloat() / length).coerceIn(0f, 1f)
}

/** Indices of the chapters that ended before [position], i.e. have been listened to. */
fun playedChapters(chapters: List<DomainChapter>, position: Duration): Set<Int> =
	chapters.indices.filterTo(mutableSetOf()) { chapters[it].end <= position }
