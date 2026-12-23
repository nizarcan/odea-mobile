/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.audiobook

import io.github.nizarcan.odea.domain.model.DomainBookProgress
import io.github.nizarcan.odea.domain.model.audiobook.DomainBook
import io.github.nizarcan.odea.domain.model.audiobook.DomainBookAuthor
import io.github.nizarcan.odea.domain.model.audiobook.DomainBookSeriesRef
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class AudiobookLogicTest {
	private fun book(
		id: String,
		title: String = id,
		author: String = "Author",
		sequence: String? = null,
		addedAt: Long = 0L,
		duration: Duration = 10.minutes,
		progress: DomainBookProgress? = null,
		downloaded: Boolean = false,
		year: Int? = null
	) = DomainBook(
		id = id,
		title = title,
		authors = listOf(DomainBookAuthor(id = "artist", name = author)),
		series = sequence?.let {
			listOf(DomainBookSeriesRef(id = "series", name = "Series", sequence = it))
		} ?: emptyList(),
		duration = duration,
		addedAt = Instant.fromEpochMilliseconds(addedAt),
		progress = progress,
		isDownloaded = downloaded,
		year = year
	)

	private fun progress(
		albumId: String,
		current: Duration,
		total: Duration = 10.minutes,
		finished: Boolean = false,
		lastUpdate: Long = 0L
	) = DomainBookProgress(
		albumId = albumId,
		currentTime = current,
		duration = total,
		progress = (current / total).toFloat(),
		isFinished = finished,
		lastUpdate = Instant.fromEpochMilliseconds(lastUpdate)
	)

	@Test
	fun stripsHtmlAndDecodesEntities() {
		val html = "<p>Hello <b>world</b>&nbsp;&amp; friends</p><script>bad()</script><p>Bye</p>"

		assertEquals("Hello world & friends\nBye", htmlToPlainText(html))
		assertNull(htmlToPlainText(null))
		assertNull(htmlToPlainText("   "))
	}

	@Test
	fun parsesSeriesSequenceNumbers() {
		assertEquals(2.5, sequenceSortKey("2.5"))
		assertEquals(2.0, sequenceSortKey(" 2 "))
		assertNull(sequenceSortKey(null))
		assertNull(sequenceSortKey(""))
		assertNull(sequenceSortKey("book two"))
	}

	@Test
	fun ordersSeriesBySequenceAndPutsUnnumberedLast() {
		val books = listOf(
			book("3", sequence = "3"),
			book("un", sequence = null),
			book("1", sequence = "1"),
			book("2.5", sequence = "2.5"),
			book("2", sequence = "2")
		)

		assertEquals(listOf("1", "2", "2.5", "3", "un"), orderSeriesBooks(books).map { it.id })
	}

	@Test
	fun filtersByProgressAndDownloadState() {
		val books = listOf(
			book("none"),
			book("started", progress = progress("started", 3.minutes)),
			book("finished", progress = progress("finished", 10.minutes, finished = true)),
			book("downloaded", downloaded = true)
		)

		assertEquals(4, filterBooks(books, BookFilter.All).size)
		assertEquals(listOf("started"), filterBooks(books, BookFilter.InProgress).map { it.id })
		assertEquals(listOf("none", "downloaded"), filterBooks(books, BookFilter.NotStarted).map { it.id })
		assertEquals(listOf("finished"), filterBooks(books, BookFilter.Finished).map { it.id })
		assertEquals(listOf("downloaded"), filterBooks(books, BookFilter.Downloaded).map { it.id })
	}

	@Test
	fun sortsByTitleAuthorAndRecentListening() {
		val books = listOf(
			book("b", title = "Beta", author = "Zed", progress = progress("b", 1.minutes, lastUpdate = 100)),
			book("a", title = "alpha", author = "Amy", progress = progress("a", 1.minutes, lastUpdate = 200)),
			book("c", title = "Gamma", author = "Amy")
		)

		assertEquals(listOf("a", "b", "c"), sortBooks(books, BookSort.Title).map { it.id })
		assertEquals(listOf("a", "c", "b"), sortBooks(books, BookSort.Author).map { it.id })
		assertEquals(listOf("a", "b", "c"), sortBooks(books, BookSort.RecentlyListened).map { it.id })
	}

	@Test
	fun formatsRemainingTime() {
		assertEquals("3h 25m", formatTimeLeft(205.minutes))
		assertEquals("25m", formatTimeLeft(25.minutes))
		assertEquals("45s", formatTimeLeft(45.seconds))
		assertEquals("0m", formatTimeLeft(Duration.ZERO))
	}

	@Test
	fun formatsProgressLinesForTheBookHero() {
		val started = book("started", progress = progress("started", 2.minutes))
		val finished = book("finished", progress = progress("finished", 10.minutes, finished = true))
		val notStarted = book("none")

		assertEquals("20% · 8m left", progressLine(started))
		assertNull(progressLine(finished))
		assertNull(progressLine(notStarted))

		assertEquals(8.minutes, remainingDuration(started))
		assertEquals(10.minutes, remainingDuration(notStarted))
		assertEquals(Duration.ZERO, remainingDuration(finished))
	}
}

class SeriesNextUpTest {
	private fun book(
		id: String,
		sequence: String?,
		progress: DomainBookProgress? = null,
		title: String = id
	) = DomainBook(
		id = id,
		title = title,
		series = listOf(
			DomainBookSeriesRef(id = "series", name = "Series", sequence = sequence)
		),
		progress = progress
	)

	private fun progress(
		id: String,
		current: Long,
		finished: Boolean = false,
		lastUpdate: Long = 0L
	) = DomainBookProgress(
		albumId = id,
		currentTime = kotlin.time.Duration.parse("${current}s"),
		duration = kotlin.time.Duration.parse("1000s"),
		progress = current / 1000f,
		isFinished = finished,
		lastUpdate = kotlin.time.Instant.fromEpochMilliseconds(lastUpdate)
	)

	@Test
	fun prefersTheMostRecentlyListenedBookWhenSomethingIsInProgress() {
		val slowHorses = book("1", "1")
		val deadLions = book("2", "2", progress("2", 100, lastUpdate = 10))
		val realTigers = book("3", "3", progress("3", 50, lastUpdate = 20))

		val next = nextUpInSeries(listOf(slowHorses, deadLions, realTigers), "series")

		assertEquals("3", next?.book?.id)
		assertEquals(true, next?.isContinue)
	}

	@Test
	fun continuesWithTheFirstUnfinishedBookAfterTheLastFinishedOne() {
		val first = book("1", "1", progress("1", 1000, finished = true))
		val second = book("2", "2", progress("2", 1000, finished = true))
		val third = book("3", "3")
		val fourth = book("4", "4")

		val next = nextUpInSeries(listOf(first, second, third, fourth), "series")

		assertEquals("3", next?.book?.id)
		assertEquals(false, next?.isContinue)
	}

	@Test
	fun startsAtTheFirstBookWhenNothingWasFinished() {
		val second = book("2", "2")
		val first = book("1", "1")

		val next = nextUpInSeries(listOf(second, first), "series")

		assertEquals("1", next?.book?.id)
		assertEquals(false, next?.isContinue)
	}

	@Test
	fun showsNoCardWhenEveryBookIsFinished() {
		val first = book("1", "1", progress("1", 1000, finished = true))
		val second = book("2", "2", progress("2", 1000, finished = true))

		assertNull(nextUpInSeries(listOf(first, second), "series"))
	}

	@Test
	fun ordersBooksInASeriesByItsOwnSequence() {
		val duneSeries = DomainBookSeriesRef(id = "dune", name = "Dune", sequence = "1")
		val sequenceSeries = DomainBookSeriesRef(id = "sequence", name = "The Dune Sequence", sequence = "12")
		val dune = DomainBook(
			id = "dune-1",
			title = "Dune",
			series = listOf(duneSeries, sequenceSeries)
		)
		val messiah = DomainBook(
			id = "dune-2",
			title = "Dune Messiah",
			series = listOf(
				DomainBookSeriesRef(id = "dune", name = "Dune", sequence = "2"),
				DomainBookSeriesRef(id = "sequence", name = "The Dune Sequence", sequence = "13")
			)
		)

		assertEquals(listOf("dune-1", "dune-2"), orderSeriesBooks(listOf(messiah, dune), "dune").map { it.id })
		assertEquals(listOf("dune-1", "dune-2"), orderSeriesBooks(listOf(messiah, dune), "sequence").map { it.id })
	}
}
