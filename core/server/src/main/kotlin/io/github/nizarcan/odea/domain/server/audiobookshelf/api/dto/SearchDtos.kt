/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class AbsSearchResponse(
	val book: List<AbsBookSearchResult> = emptyList(),
	val authors: List<AbsAuthor> = emptyList(),
	val series: List<AbsSearchSeries> = emptyList(),
	val narrators: List<AbsNarrator> = emptyList(),
	val genres: List<String> = emptyList()
)

@Serializable
internal data class AbsBookSearchResult(
	val libraryItem: AbsLibraryItem? = null
)

@Serializable
internal data class AbsSearchSeries(
	val series: AbsSeriesRef? = null,
	val books: List<AbsLibraryItem> = emptyList()
)

@Serializable
internal data class AbsNarrator(
	val name: String? = null,
	val numBooks: Int? = null
)
