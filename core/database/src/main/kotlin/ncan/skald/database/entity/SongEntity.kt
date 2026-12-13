/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.database.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlinx.serialization.Serializable
import ncan.skald.domain.model.DomainContributor
import ncan.skald.domain.model.DomainExplicitStatus
import ncan.skald.domain.model.DomainReplayGain
import ncan.skald.domain.model.DomainSongArtist
import kotlin.time.Duration
import kotlin.time.Instant

@Serializable
@Entity(
	indices = [
		Index(value = ["belongsToAlbumId"]),
		Index(value = ["artistId"]),
		Index(value = ["starredAt"]),
		Index(value = ["playCount"]),
		Index(value = ["coverArtId"]),
		Index(value = ["belongsToAlbumId", "discNumber", "trackNumber"])
	]
)
data class SongEntity(
	@PrimaryKey val songId: String,
	val title: String,
	val artistName: String?,
	val artistId: String,
	val albumTitle: String?,
	val belongsToAlbumId: String?,
	val parentId: String?,
	val comment: String?,
	val trackNumber: Int?,
	val discNumber: Int?,
	val isrc: List<String>,
	val year: Int?,
	val genre: String?,
	val genres: List<String>,
	val moods: List<String>,
	val duration: Duration,
	val bpm: Int?,
	val contributors: List<DomainContributor>,
	val playCount: Int = 0,
	val userRating: Int?,
	val averageRating: Float?,
	val bitRate: Int?,
	val bitDepth: Int?,
	val sampleRate: Int?,
	val audioChannelCount: Int?,
	val replayGain: DomainReplayGain?,
	val fileSize: Long,
	val fileExtension: String?,
	val mimeType: String?,
	val filePath: String?,
	val starredAt: Instant?,
	val coverArtId: String?,
	val musicBrainzId: String?,
	val explicitStatus: DomainExplicitStatus,
	val artists: List<DomainSongArtist>,
	val albumArtists: List<DomainSongArtist>,
	val isExternal: Boolean
)
