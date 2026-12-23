/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.mapper

import io.github.nizarcan.odea.database.entity.AlbumEntity
import io.github.nizarcan.odea.database.relation.AlbumWithSongs
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainSong

fun AlbumEntity.toDomainModel(songs: List<DomainSong> = emptyList()) = DomainAlbum(
	id = this.albumId,
	name = this.name,
	artistId = this.artistId,
	artistName = this.artistName,
	displayArtist = this.displayArtist,
	coverArtId = this.coverArtId,
	songCount = this.songCount,
	duration = this.duration,
	year = this.year,
	genre = this.genre,
	starredAt = this.starredAt,
	userRating = this.userRating,
	musicBrainzId = this.musicBrainzId,
	createdAt = this.createdAt,
	lastPlayedAt = this.lastPlayedAt,
	playCount = this.playCount,
	genres = this.genres,
	version = this.version,
	songs = songs,
	chapters = this.chapters.orEmpty(),
	isExternal = this.isExternal
)

fun AlbumWithSongs.toDomainModel() = album.toDomainModel(
	songs = songs
		.map { it.toDomainModel() }
		.sortedBy { it.trackNumber }
)

fun DomainAlbum.toEntity(
	artistIdOverride: String? = null,
	artistNameOverride: String? = null
) = AlbumEntity(
	albumId = this.id,
	name = this.name,
	artistId = artistIdOverride ?: this.artistId,
	artistName = artistNameOverride ?: this.artistName,
	coverArtId = this.coverArtId,
	songCount = this.songCount,
	duration = this.duration,
	year = this.year,
	genre = this.genre,
	starredAt = this.starredAt,
	userRating = this.userRating,
	musicBrainzId = this.musicBrainzId,
	createdAt = this.createdAt,
	lastPlayedAt = this.lastPlayedAt,
	playCount = this.playCount,
	genres = this.genres,
	version = this.version,
	chapters = this.chapters.takeIf { it.isNotEmpty() },
	isExternal = this.isExternal,
	displayArtist = this.displayArtist
)
