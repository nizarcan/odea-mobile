/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model.audiobook

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import io.github.nizarcan.odea.domain.model.DomainBookProgress
import io.github.nizarcan.odea.domain.model.DomainChapter
import kotlin.time.Duration
import kotlin.time.Instant

@Immutable
@Serializable
data class DomainBookMetadata(
	val subtitle: String? = null,
	val narrators: List<String> = emptyList(),
	val description: String? = null,
	val publisher: String? = null,
	val language: String? = null,
	val isbn: String? = null,
	val asin: String? = null,
	val explicit: Boolean = false,
	val addedAt: Instant? = null,
	val series: List<DomainBookSeriesRef> = emptyList()
)

@Immutable
@Serializable
data class DomainBookAuthor(
	val id: String,
	val name: String
)

@Immutable
@Serializable
data class DomainBookSeriesRef(
	val id: String,
	val name: String,
	val sequence: String?
)

@Immutable
data class DomainBook(
	val id: String,
	val title: String,
	val subtitle: String? = null,
	val authors: List<DomainBookAuthor> = emptyList(),
	val narrators: List<String> = emptyList(),
	val series: List<DomainBookSeriesRef> = emptyList(),
	val duration: Duration = Duration.ZERO,
	val chapterCount: Int = 0,
	val coverArtId: String? = null,
	val description: String? = null,
	val genres: List<String> = emptyList(),
	val publisher: String? = null,
	val year: Int? = null,
	val language: String? = null,
	val isbn: String? = null,
	val addedAt: Instant = Instant.fromEpochMilliseconds(0),
	val progress: DomainBookProgress? = null,
	val isDownloaded: Boolean = false,
	val downloadedBytes: Long = 0L,
	val chapters: List<DomainChapter> = emptyList()
) {
	val isFinished: Boolean
		get() = progress?.isFinished == true

	val hasProgress: Boolean
		get() = progress != null && !progress.isFinished && progress.currentTime > Duration.ZERO
}

@Immutable
data class DomainSeries(
	val id: String,
	val name: String,
	val description: String? = null,
	val books: List<DomainBook> = emptyList()
)

@Immutable
data class DomainAuthor(
	val id: String,
	val name: String,
	val description: String? = null,
	val imageUrl: String? = null,
	val books: List<DomainBook> = emptyList()
)

@Immutable
data class DomainAudiobookLibrary(
	val id: String,
	val name: String,
	val mediaType: String
)

/** A server side home shelf (continue listening, discover, ...). */
@Immutable
data class DomainAudiobookShelf(
	val id: String,
	val label: String,
	val type: String,
	val albumIds: List<String> = emptyList()
)

@Immutable
data class DomainAudiobookSearchResult(
	val albumIds: List<String> = emptyList(),
	val authors: List<DomainBookAuthor> = emptyList(),
	val series: List<DomainSeries> = emptyList(),
	val narrators: List<String> = emptyList()
)
