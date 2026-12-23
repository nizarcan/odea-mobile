/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class AbsItemsPage(
	val results: List<AbsLibraryItem> = emptyList(),
	val total: Int = 0,
	val limit: Int = 0,
	val page: Int = 0
)

@Serializable
internal data class AbsLibraryItem(
	val id: String? = null,
	val ino: String? = null,
	val libraryId: String? = null,
	val addedAt: Long? = null,
	val updatedAt: Long? = null,
	val mediaType: String? = null,
	val path: String? = null,
	val relPath: String? = null,
	val media: AbsBookMedia? = null
)

@Serializable
internal data class AbsBookMedia(
	val id: String? = null,
	val metadata: AbsBookMetadata? = null,
	val duration: Double? = null,
	val numTracks: Int? = null,
	val numAudioFiles: Int? = null,
	val numChapters: Int? = null,
	val size: Long? = null,
	val tracks: List<AbsAudioTrack> = emptyList(),
	val audioFiles: List<AbsAudioTrack> = emptyList(),
	val chapters: List<AbsChapter> = emptyList()
)

@Serializable
internal data class AbsChapter(
	val id: Int? = null,
	val title: String? = null,
	val start: Double? = null,
	val end: Double? = null
)

@Serializable
internal data class AbsBookMetadata(
	val title: String? = null,
	val subtitle: String? = null,
	val authorName: String? = null,
	val authorNameLF: String? = null,
	val narratorName: String? = null,
	val seriesName: String? = null,
	val genres: List<String> = emptyList(),
	val publishedYear: String? = null,
	val publishedDate: String? = null,
	val publisher: String? = null,
	val description: String? = null,
	val descriptionPlain: String? = null,
	val isbn: String? = null,
	val asin: String? = null,
	val language: String? = null,
	val explicit: Boolean? = null,
	val abridged: Boolean? = null,
	val authors: List<AbsAuthorRef> = emptyList(),
	val narrators: List<String> = emptyList(),
	val series: List<AbsSeriesRef> = emptyList()
)

@Serializable
internal data class AbsAudioTrack(
	val index: Int? = null,
	val ino: String? = null,
	val startOffset: Double? = null,
	val duration: Double? = null,
	val title: String? = null,
	val contentUrl: String? = null,
	val mimeType: String? = null,
	val codec: String? = null,
	val format: String? = null,
	val bitRate: Int? = null,
	val channels: Int? = null,
	val channelLayout: String? = null,
	val language: String? = null,
	val metadata: AbsFileMetadata? = null
)

@Serializable
internal data class AbsFileMetadata(
	val filename: String? = null,
	val ext: String? = null,
	val path: String? = null,
	val relPath: String? = null,
	val size: Long? = null,
	val mtimeMs: Long? = null,
	val ctimeMs: Long? = null
)

@Serializable
internal data class AbsSeriesRef(
	val id: String? = null,
	val name: String? = null,
	val sequence: String? = null,
	val description: String? = null
)
