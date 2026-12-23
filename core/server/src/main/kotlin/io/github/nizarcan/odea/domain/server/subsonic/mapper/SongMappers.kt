/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.subsonic.mapper

import dev.zt64.subsonic.api.model.Song as ApiSong
import io.github.nizarcan.odea.database.entity.SongEntity
import io.github.nizarcan.odea.database.mapper.toDomainModel
import io.github.nizarcan.odea.domain.model.DomainContributor
import io.github.nizarcan.odea.domain.model.DomainExplicitStatus
import io.github.nizarcan.odea.domain.model.DomainReplayGain
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.DomainSongArtist
import kotlin.time.Duration.Companion.seconds

fun ApiSong.toEntity(
	artistIdOverride: String? = null,
	artistNameOverride: String? = null
) = SongEntity(
	songId = this.id,
	title = this.title,
	artistName = artistNameOverride ?: this.artistName,
	artistId = artistIdOverride ?: this.artistId ?: "unknown artist",
	albumTitle = this.albumTitle,
	belongsToAlbumId = this.albumId,
	coverArtId = this.coverArtId,
	duration = this.duration ?: 0.seconds,
	trackNumber = this.trackNumber,
	discNumber = this.discNumber,
	year = this.year,
	genre = this.genre,
	bitRate = this.bitRate,
	mimeType = this.mimeType,
	fileExtension = this.fileExtension,
	filePath = this.filePath,
	starredAt = this.starredAt,
	parentId = this.parentId,
	genres = this.genres,
	moods = this.moods,
	isrc = this.isrc,
	bpm = this.bpm,
	comment = this.comment,
	playCount = this.playCount,
	userRating = this.userRating,
	averageRating = this.averageRating,
	bitDepth = this.bitDepth,
	sampleRate = this.sampleRate,
	audioChannelCount = this.audioChannelCount,
	fileSize = this.fileSize ?: 0L,
	musicBrainzId = this.musicBrainzId,
	contributors = this.contributors.map {
		DomainContributor(
			role = it.role,
			subRole = it.subRole,
			artistId = it.artist.id,
			artistName = it.artist.name
		)
	},
	replayGain = this.replayGain?.let {
		DomainReplayGain(
			albumGain = it.albumGain,
			albumPeak = it.albumPeak,
			trackGain = it.trackGain,
			trackPeak = it.trackPeak,
			baseGain = it.baseGain,
			fallbackGain = it.fallbackGain
		)
	},
	explicitStatus = when (this.explicitStatus) {
		ApiSong.ExplicitStatus.EXPLICIT -> DomainExplicitStatus.Explicit
		ApiSong.ExplicitStatus.CLEAN -> DomainExplicitStatus.Clean
		else -> DomainExplicitStatus.Unknown
	},
	artists = this.artists.map {
		DomainSongArtist(
			id = it.id,
			name = it.name
		)
	},
	albumArtists = this.albumArtists.map {
		DomainSongArtist(
			id = it.id,
			name = it.name
		)
	},
	isExternal = this.isExternal
)

fun ApiSong.toDomainModel(): DomainSong = toEntity().toDomainModel()
