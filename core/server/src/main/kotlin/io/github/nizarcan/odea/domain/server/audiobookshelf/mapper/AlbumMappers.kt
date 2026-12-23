/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf.mapper

import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainChapter
import io.github.nizarcan.odea.domain.model.audiobook.DomainBookMetadata
import io.github.nizarcan.odea.domain.model.audiobook.DomainBookSeriesRef
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsLibraryItem
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal fun AbsLibraryItem.toDomainAlbum(songs: List<io.github.nizarcan.odea.domain.model.DomainSong> = emptyList()): DomainAlbum {
	val metadata = media?.metadata
	val authors = metadata?.authors.orEmpty()
	val authorName = metadata?.authorName?.takeIf { it.isNotBlank() }
		?: authors.mapNotNull { author -> author.name?.takeIf { it.isNotBlank() } }
			.joinToString(", ")
			.takeIf { it.isNotBlank() }

	val trackCount = media?.numTracks ?: media?.tracks?.size ?: 0
	val chapters = media?.chapters.orEmpty().mapIndexedNotNull { index, chapter ->
		val start = chapter.start ?: return@mapIndexedNotNull null
		val end = chapter.end ?: return@mapIndexedNotNull null
		val title = chapter.title?.takeIf { it.isNotBlank() }
			?: return@mapIndexedNotNull null

		DomainChapter(
			id = chapter.id ?: index,
			title = title,
			start = start.seconds,
			end = end.seconds
		)
	}

	return DomainAlbum(
		id = id.orEmpty(),
		name = metadata?.title?.takeIf { it.isNotBlank() } ?: "Unknown Title",
		artistName = authorName,
		artistId = authors.firstOrNull()?.id.orEmpty(),
		displayArtist = authorName,
		year = metadata?.publishedYear?.toIntOrNull(),
		coverArtId = id,
		genre = metadata?.genres?.firstOrNull(),
		genres = metadata?.genres.orEmpty(),
		songCount = if (trackCount > 0) trackCount else songs.size,
		duration = media?.duration?.let { (it * 1000).toLong().milliseconds },
		createdAt = Instant.fromEpochMilliseconds(addedAt ?: 0L),
		starredAt = null,
		lastPlayedAt = null,
		playCount = 0,
		userRating = null,
		version = null,
		musicBrainzId = null,
		songs = songs,
		chapters = chapters,
		bookMetadata = DomainBookMetadata(
			subtitle = metadata?.subtitle?.takeIf { it.isNotBlank() },
			narrators = metadata?.narrators.orEmpty(),
			description = metadata?.description?.takeIf { it.isNotBlank() },
			publisher = metadata?.publisher?.takeIf { it.isNotBlank() },
			language = metadata?.language?.takeIf { it.isNotBlank() },
			isbn = metadata?.isbn?.takeIf { it.isNotBlank() },
			asin = metadata?.asin?.takeIf { it.isNotBlank() },
			explicit = metadata?.explicit == true,
			addedAt = Instant.fromEpochMilliseconds(addedAt ?: 0L),
			series = metadata?.series.orEmpty().mapNotNull { series ->
				val seriesId = series.id ?: return@mapNotNull null
				DomainBookSeriesRef(
					id = seriesId,
					name = series.name.orEmpty(),
					sequence = series.sequence?.takeIf { it.isNotBlank() }
				)
			}
		)
	)
}
