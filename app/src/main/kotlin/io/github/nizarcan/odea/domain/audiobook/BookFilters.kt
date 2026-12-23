/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.audiobook

import io.github.nizarcan.odea.domain.model.audiobook.DomainBook
import kotlin.time.Duration.Companion.ZERO

enum class BookFilter {
	All,
	InProgress,
	NotStarted,
	Finished,
	Downloaded
}

enum class BookSort {
	Title,
	Author,
	RecentlyAdded,
	RecentlyListened,
	Duration,
	Year
}

fun DomainBook.matchesFilter(filter: BookFilter): Boolean {
	val progress = this.progress

	return when (filter) {
		BookFilter.All -> true
		BookFilter.InProgress -> hasProgress
		BookFilter.NotStarted -> progress == null ||
			(progress.currentTime <= ZERO && !progress.isFinished)
		BookFilter.Finished -> isFinished
		BookFilter.Downloaded -> isDownloaded
	}
}

fun filterBooks(books: List<DomainBook>, filter: BookFilter): List<DomainBook> =
	books.filter { it.matchesFilter(filter) }

fun sortBooks(books: List<DomainBook>, sort: BookSort): List<DomainBook> = when (sort) {
	BookSort.Title -> books.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
	BookSort.Author -> books.sortedWith(
		compareBy<DomainBook, String>(String.CASE_INSENSITIVE_ORDER) {
			it.authors.firstOrNull()?.name ?: ""
		}.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
	)

	BookSort.RecentlyAdded -> books.sortedByDescending { it.addedAt }
	BookSort.RecentlyListened -> books.sortedByDescending { it.progress?.lastUpdate }
	BookSort.Duration -> books.sortedByDescending { it.duration }
	BookSort.Year -> books.sortedByDescending { it.year ?: 0 }
}

/**
 * Numeric sort key for a series sequence ("2.5" -> 2.5). Volumes without a sequence go last.
 */
fun sequenceSortKey(sequence: String?): Double? =
	sequence?.trim()?.takeIf { it.isNotEmpty() }?.toDoubleOrNull()

/** The sequence of a book inside [seriesId], falling back to any series when it is not linked. */
fun DomainBook.sequenceIn(seriesId: String? = null): String? =
	series.firstOrNull { it.id == seriesId }?.sequence
		?: series.firstOrNull()?.sequence

fun orderSeriesBooks(books: List<DomainBook>, seriesId: String? = null): List<DomainBook> {
	if (books.size <= 1) return books
	val keys = books.associateWith { sequenceSortKey(it.sequenceIn(seriesId)) ?: Double.MAX_VALUE }
	return books.sortedWith(
		compareBy<DomainBook> { keys.getValue(it) }
			.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
	)
}

/** The book the series page offers to continue with, and whether it is a resume. */
data class SeriesNextUp(
	val book: DomainBook,
	val isContinue: Boolean
)

private fun DomainBook.isInProgress() = hasProgress

/**
 * The next book of a series:
 * - the most recently listened book if the series has unfinished progress;
 * - otherwise the first unfinished book after the last finished one, in sequence order;
 * - null when every book is finished.
 */
fun nextUpInSeries(books: List<DomainBook>, seriesId: String? = null): SeriesNextUp? {
	val ordered = orderSeriesBooks(books, seriesId)

	ordered
		.filter { it.isInProgress() }
		.maxByOrNull { it.progress?.lastUpdate ?: kotlin.time.Instant.fromEpochMilliseconds(0) }
		?.let { return SeriesNextUp(book = it, isContinue = true) }

	if (ordered.isEmpty()) return null

	val lastFinishedIndex = ordered.indexOfLast { it.isFinished }
	val candidates = if (lastFinishedIndex >= 0) {
		ordered.drop(lastFinishedIndex + 1)
	} else {
		ordered
	}

	return candidates
		.firstOrNull { !it.isFinished }
		?.let { SeriesNextUp(book = it, isContinue = false) }
}
