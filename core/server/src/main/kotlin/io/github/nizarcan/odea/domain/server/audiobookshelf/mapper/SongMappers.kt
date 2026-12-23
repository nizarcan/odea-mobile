/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf.mapper

import io.github.nizarcan.odea.domain.model.DomainExplicitStatus
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.DomainSongArtist
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsAudioTrack
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsBookMetadata
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsLibraryItem
import io.github.nizarcan.odea.domain.server.audiobookshelf.buildSongId
import kotlin.time.Duration.Companion.seconds

/**
 * Maps the (expanded) book's tracks to domain songs. Audiobookshelf exposes both `tracks` (the
 * playback order, which is what we want) and `audioFiles` (the files on disk); fall back to the
 * latter when a server does not return `tracks`.
 */
internal fun AbsLibraryItem.toDomainSongs(): List<DomainSong> {
	val media = media ?: return emptyList()
	val tracks = media.tracks.ifEmpty { media.audioFiles }.sortedBy { it.index ?: Int.MAX_VALUE }
	if (tracks.isEmpty()) return emptyList()

	return tracks.mapIndexed { position, track ->
		track.toDomainSong(
			item = this,
			metadata = media.metadata,
			trackCount = tracks.size,
			position = position
		)
	}
}

internal fun AbsAudioTrack.toDomainSong(
	item: AbsLibraryItem,
	metadata: AbsBookMetadata?,
	trackCount: Int,
	position: Int
): DomainSong {
	val itemId = item.id.orEmpty()
	val trackIndex = index ?: (position + 1)
	val ino = ino
		?: item.media?.audioFiles?.getOrNull(position)?.ino
		?: trackIndex.toString()

	val fileMetadata = this.metadata
	val extension = fileMetadata?.ext?.removePrefix(".")
	val bookTitle = metadata?.title?.takeIf { it.isNotBlank() }
	// ABS sets `title` to the raw file name (with extension) for multi-file books
	val trackTitle = (title?.takeIf { it.isNotBlank() } ?: fileMetadata?.filename)
		?.stripAudioFileExtension()
		?.takeIf { it.isNotBlank() }

	val title = when {
		trackCount <= 1 -> bookTitle ?: trackTitle ?: "Unknown Title"
		else -> trackTitle ?: bookTitle?.let { "$it - Track $trackIndex" } ?: "Track $trackIndex"
	}

	val songArtists = metadata?.authors.orEmpty().mapNotNull { author ->
		val name = author.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
		DomainSongArtist(id = author.id.orEmpty(), name = name)
	}

	val authorName = metadata?.authorName?.takeIf { it.isNotBlank() }
		?: songArtists.joinToString(", ") { it.name }.takeIf { it.isNotBlank() }

	val duration = duration?.seconds ?: 0.seconds

	return DomainSong(
		id = buildSongId(itemId, ino),
		title = title,
		artistName = authorName,
		artistId = songArtists.firstOrNull()?.id.orEmpty(),
		albumTitle = bookTitle,
		albumId = itemId,
		parentId = itemId,
		comment = null,
		trackNumber = trackIndex,
		discNumber = null,
		isrc = emptyList(),
		year = metadata?.publishedYear?.toIntOrNull(),
		genre = metadata?.genres?.firstOrNull(),
		genres = metadata?.genres.orEmpty(),
		moods = emptyList(),
		duration = duration,
		bpm = null,
		contributors = emptyList(),
		playCount = 0,
		userRating = null,
		averageRating = null,
		bitRate = bitRate?.let { it / 1000 },
		bitDepth = null,
		sampleRate = null,
		audioChannelCount = channels,
		replayGain = null,
		fileSize = fileMetadata?.size ?: 0L,
		fileExtension = extension,
		mimeType = mimeType ?: mimeTypeForExtension(extension),
		filePath = fileMetadata?.path,
		starredAt = null,
		coverArtId = itemId,
		musicBrainzId = null,
		explicitStatus = DomainExplicitStatus.Unknown,
		artists = songArtists,
		albumArtists = songArtists
	)
}

private val AUDIO_FILE_EXTENSIONS = setOf(
	"mp3", "mp2", "m4a", "m4b", "mp4", "aac", "ogg", "oga", "opus",
	"flac", "wav", "wma", "aiff", "aif"
)

private fun String.stripAudioFileExtension(): String {
	val separator = lastIndexOf('.')
	if (separator <= 0 || separator == lastIndex) return this

	val extension = substring(separator + 1).lowercase()
	if (extension !in AUDIO_FILE_EXTENSIONS) return this

	return substring(0, separator)
}

private fun mimeTypeForExtension(extension: String?): String? = when (extension?.lowercase()) {
	"mp3", "mp2" -> "audio/mpeg"
	"m4a", "m4b", "mp4", "aac" -> "audio/mp4"
	"ogg", "oga", "opus" -> "audio/ogg"
	"flac" -> "audio/flac"
	"wav" -> "audio/wav"
	"wma" -> "audio/x-ms-wma"
	"aiff", "aif" -> "audio/aiff"
	else -> null
}
