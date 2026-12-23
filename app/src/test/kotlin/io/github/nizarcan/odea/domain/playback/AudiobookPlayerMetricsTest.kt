/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.playback

import io.github.nizarcan.odea.domain.model.DomainChapter
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class AudiobookPlayerMetricsTest {
	private val chapters = listOf(
		DomainChapter(id = 0, title = "One", start = 0.seconds, end = 10.minutes),
		DomainChapter(id = 1, title = "Two", start = 10.minutes, end = 30.minutes),
		DomainChapter(id = 2, title = "Three", start = 30.minutes, end = 40.minutes)
	)

	@Test
	fun ticksAreTheChapterStartsWithoutTheBookEdges() {
		assertEquals(
			listOf(0.25f, 0.75f),
			chapterTickFractions(chapters, 40.minutes)
		)
	}

	@Test
	fun ticksCloserThanTheMinimumSpacingAreDropped() {
		val shortChapters = listOf(
			DomainChapter(title = "One", start = 0.seconds, end = 1.minutes),
			DomainChapter(title = "Two", start = 1.minutes, end = 2.minutes),
			DomainChapter(title = "Three", start = 2.minutes, end = 100.minutes)
		)

		// 1% and 2% of the book: the second is too close to the first with a 5% gap.
		assertEquals(
			listOf(0.01f),
			chapterTickFractions(shortChapters, 100.minutes, minSpacing = 0.05f)
		)
	}

	@Test
	fun ticksNeedARealBookDuration() {
		assertEquals(emptyList(), chapterTickFractions(chapters, 0.minutes))
		assertEquals(emptyList(), chapterTickFractions(emptyList(), 40.minutes))
	}

	@Test
	fun timeLeftIsClampedAtZero() {
		assertEquals(5.minutes, timeLeftInChapter(chapters[1], 25.minutes))
		assertEquals(0.seconds, timeLeftInChapter(chapters[1], 45.minutes))
		assertEquals(20.minutes, timeLeftInBook(40.minutes, 20.minutes))
		assertEquals(0.seconds, timeLeftInBook(40.minutes, 50.minutes))
	}

	@Test
	fun listeningTimeIsMediaTimeDividedBySpeed() {
		assertEquals(1.hours + 40.minutes, listeningTimeAtSpeed(2.hours, 1.2f))
		assertEquals(2.hours, listeningTimeAtSpeed(2.hours, 1f))
		assertEquals(2.hours, listeningTimeAtSpeed(2.hours, 0f))
	}

	@Test
	fun chapterProgressIsClampedInsideTheChapter() {
		assertEquals(0.5f, chapterProgressFraction(chapters[1], 20.minutes))
		assertEquals(0f, chapterProgressFraction(chapters[1], 5.minutes))
		assertEquals(1f, chapterProgressFraction(chapters[1], 40.minutes))
	}

	@Test
	fun bookProgressIsTheFractionOfTheWholeBook() {
		assertEquals(0.5f, bookProgressFraction(40.minutes, 20.minutes))
		assertEquals(0f, bookProgressFraction(0.minutes, 20.minutes))
		assertEquals(1f, bookProgressFraction(40.minutes, 60.minutes))
	}

	@Test
	fun playedChaptersAreTheOnesThatEnded() {
		assertEquals(emptySet(), playedChapters(chapters, 5.minutes))
		assertEquals(setOf(0), playedChapters(chapters, 10.minutes))
		assertEquals(setOf(0, 1), playedChapters(chapters, 30.minutes))
		assertEquals(setOf(0, 1, 2), playedChapters(chapters, 60.minutes))
	}
}
