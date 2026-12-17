/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.database.mapper

import ncan.skald.database.dao.BookRow
import ncan.skald.database.dao.BookSeriesRow
import ncan.skald.database.entity.ArtistEntity
import ncan.skald.database.entity.BookMetadataEntity
import ncan.skald.database.entity.BookProgressEntity
import ncan.skald.database.entity.BookSeriesCrossRef
import ncan.skald.database.entity.SeriesEntity
import ncan.skald.domain.model.DomainAlbum
import ncan.skald.domain.model.DomainBookProgress
import ncan.skald.domain.model.audiobook.DomainAuthor
import ncan.skald.domain.model.audiobook.DomainBook
import ncan.skald.domain.model.audiobook.DomainBookAuthor
import ncan.skald.domain.model.audiobook.DomainBookMetadata
import ncan.skald.domain.model.audiobook.DomainBookSeriesRef
import ncan.skald.domain.model.audiobook.DomainSeries
import kotlin.time.Duration

fun DomainAlbum.toBookMetadataEntity(): BookMetadataEntity? {
	val metadata = this.bookMetadata ?: return null

	return BookMetadataEntity(
		albumId = id,
		subtitle = metadata.subtitle,
		narrators = metadata.narrators,
		description = metadata.description,
		publisher = metadata.publisher,
		language = metadata.language,
		isbn = metadata.isbn,
		asin = metadata.asin,
		explicit = metadata.explicit,
		addedAt = metadata.addedAt ?: createdAt
	)
}

fun DomainAlbum.toBookSeriesCrossRef(seriesId: String, sequence: String?): BookSeriesCrossRef =
	BookSeriesCrossRef(albumId = id, seriesId = seriesId, sequence = sequence)

fun DomainBookProgress.toProgressEntity(): BookProgressEntity = BookProgressEntity(
	albumId = albumId,
	currentTime = currentTime,
	duration = duration,
	progress = progress,
	isFinished = isFinished,
	lastUpdate = lastUpdate,
	finishedAt = if (isFinished) lastUpdate else null
)

fun BookProgressEntity.toDomainProgress(): DomainBookProgress = DomainBookProgress(
	albumId = albumId,
	currentTime = currentTime,
	duration = duration,
	progress = progress,
	isFinished = isFinished,
	lastUpdate = lastUpdate
)

fun SeriesEntity.toDomainSeries(books: List<DomainBook>): DomainSeries = DomainSeries(
	id = seriesId,
	name = name,
	description = description,
	books = books
)

fun ArtistEntity.toDomainAuthor(books: List<DomainBook>): DomainAuthor = DomainAuthor(
	id = artistId,
	name = name,
	description = biography,
	imageUrl = if (artistImageUrl != null) "author_$artistId" else null,
	books = books
)

fun BookSeriesRow.toDomainSeriesRef(): DomainBookSeriesRef = DomainBookSeriesRef(
	id = seriesId,
	name = seriesName,
	sequence = sequence
)

fun BookRow.toDomainBook(series: List<DomainBookSeriesRef> = emptyList()): DomainBook {
	val authors = listOfNotNull(
		artistName?.takeIf { it.isNotBlank() }?.let {
			DomainBookAuthor(id = artistId, name = it)
		}
	)

	return DomainBook(
		id = albumId,
		title = name ?: "Unknown Title",
		subtitle = metadataSubtitle,
		authors = authors,
		narrators = metadataNarrators.orEmpty(),
		series = series,
		duration = duration ?: Duration.ZERO,
		chapterCount = chapters?.size ?: 0,
		coverArtId = coverArtId,
		description = metadataDescription,
		genres = genres,
		publisher = metadataPublisher,
		year = year,
		language = metadataLanguage,
		isbn = metadataIsbn,
		addedAt = metadataAddedAt ?: addedAt,
		progress = progressLastUpdate?.let { lastUpdate ->
			DomainBookProgress(
				albumId = albumId,
				currentTime = progressCurrentTime ?: Duration.ZERO,
				duration = progressDuration ?: (duration ?: Duration.ZERO),
				progress = progressProgress ?: 0f,
				isFinished = progressIsFinished == true,
				lastUpdate = lastUpdate
			)
		},
		isDownloaded = totalSongs > 0 && downloadedSongs >= totalSongs,
		downloadedBytes = downloadedBytes,
		chapters = chapters.orEmpty()
	)
}
