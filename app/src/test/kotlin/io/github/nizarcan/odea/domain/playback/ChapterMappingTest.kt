/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.playback

import io.github.nizarcan.odea.domain.model.DomainChapter
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class ChapterMappingTest {
	private val chapters = listOf(
		DomainChapter(id = 0, title = "One", start = 0.seconds, end = 10.minutes),
		DomainChapter(id = 1, title = "Two", start = 10.minutes, end = 30.minutes),
		DomainChapter(id = 2, title = "Three", start = 30.minutes, end = 40.minutes)
	)

	@Test
	fun findsTheChapterAtAPosition() {
		assertEquals(0, chapterIndexAt(chapters, 0.seconds))
		assertEquals(0, chapterIndexAt(chapters, 9.minutes))
		assertEquals(1, chapterIndexAt(chapters, 10.minutes))
		assertEquals(1, chapterIndexAt(chapters, 29.minutes))
		assertEquals(2, chapterIndexAt(chapters, 30.minutes))
	}

	@Test
	fun positionsOutsideTheChaptersClampToTheFirstOrLastChapter() {
		assertEquals(0, chapterIndexAt(chapters, (-1).minutes))
		assertEquals(2, chapterIndexAt(chapters, 90.minutes))
	}

	@Test
	fun noChaptersHaveNoIndex() {
		assertEquals(-1, chapterIndexAt(emptyList(), 5.minutes))
	}

	@Test
	fun previousChapterRestartsTheCurrentChapterAfterThreeSeconds() {
		// 20 minutes into "Two" (10 minutes into the chapter)
		assertEquals(1, previousChapterIndex(chapters, 20.minutes))
	}

	@Test
	fun previousChapterGoesBackWithinThreeSeconds() {
		// 1 second into "Two"
		assertEquals(0, previousChapterIndex(chapters, 10.minutes + 1.seconds))
		// exactly at the start of "Two"
		assertEquals(0, previousChapterIndex(chapters, 10.minutes))
	}

	@Test
	fun previousChapterOnTheFirstChapterStaysOnIt() {
		assertEquals(0, previousChapterIndex(chapters, 2.minutes))
		assertEquals(0, previousChapterIndex(chapters, 0.seconds))
	}

	@Test
	fun previousChapterUsesACustomThreshold() {
		assertEquals(0, previousChapterIndex(chapters, 14.minutes, restartThreshold = 5.minutes))
		assertEquals(1, previousChapterIndex(chapters, 16.minutes, restartThreshold = 5.minutes))
	}

	@Test
	fun nextChapterMovesForwardAndStopsAtTheLastChapter() {
		assertEquals(1, nextChapterIndex(chapters, 0.seconds))
		assertEquals(2, nextChapterIndex(chapters, 15.minutes))
		// there is no chapter after the last one, so the action does nothing
		assertEquals(-1, nextChapterIndex(chapters, 35.minutes))
	}

	@Test
	fun chapterLookupWorksAcrossFileBoundaries() {
		// 3 files of 100s each, a chapter that starts in the first file and ends in the second
		val tracks = listOf(
			AudiobookTrack(songId = "a", duration = 100.seconds),
			AudiobookTrack(songId = "b", duration = 100.seconds),
			AudiobookTrack(songId = "c", duration = 100.seconds)
		)
		val spanning = listOf(
			DomainChapter(id = 0, title = "spanning", start = 50.seconds, end = 200.seconds),
			DomainChapter(id = 1, title = "last", start = 200.seconds, end = 300.seconds)
		)

		// 150s in book time is inside the second file
		val bookPosition = bookPositionFor(tracks, currentSongId = "b", positionInSong = 50.seconds)
		assertEquals(150.seconds, bookPosition)
		assertEquals(0, chapterIndexAt(spanning, bookPosition!!))

		val target = mapBookPositionToTrack(tracks.map { it.duration }, 150.seconds)
		assertEquals(TrackPosition(1, 50.seconds), target)
	}

	@Test
	fun chapterNavigationRequiresABookWithChapters() {
		// books without chapters keep the regular track navigation
		assertFalse(usesChapterNavigation(isBook = true, chapters = emptyList()))
		assertTrue(usesChapterNavigation(isBook = true, chapters = chapters))
		// music never uses chapter navigation, even if album data had chapters
		assertFalse(usesChapterNavigation(isBook = false, chapters = chapters))
	}

	@Test
	fun playbackStateSeparatesBooksFromChapteredBooks() {
		val chapterlessBook = AudiobookPlaybackState(albumId = "a", isBook = true)

		assertTrue(chapterlessBook.isBook)
		assertFalse(chapterlessBook.hasChapters)
		assertNull(chapterlessBook.currentChapter)

		val chapteredBook = chapterlessBook.copy(chapters = chapters, chapterIndex = 1)
		assertTrue(chapteredBook.hasChapters)
		assertEquals("Two", chapteredBook.currentChapter?.title)
	}

	@Test
	fun bookPositionIsUnknownForForeignSongs() {
		val tracks = listOf(AudiobookTrack(songId = "a", duration = 100.seconds))

		assertNull(bookPositionFor(tracks, currentSongId = "other", positionInSong = 10.seconds))
	}
}
