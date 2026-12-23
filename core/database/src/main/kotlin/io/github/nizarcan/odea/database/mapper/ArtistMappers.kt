/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.mapper

import io.github.nizarcan.odea.database.entity.ArtistEntity
import io.github.nizarcan.odea.domain.model.DomainArtist

fun ArtistEntity.toDomainModel() = DomainArtist(
	id = this.artistId,
	name = this.name,
	albumCount = this.albumCount,
	coverArtId = this.coverArtId,
	artistImageUrl = this.artistImageUrl,
	starredAt = this.starredAt,
	userRating = this.userRating,
	sortName = this.sortName,
	musicBrainzId = this.musicBrainzId,
	lastFmUrl = this.lastFmUrl,
	roles = this.roles,
	biography = this.biography,
	similarArtistIds = this.similarArtistIds
)

fun DomainArtist.toEntity() = ArtistEntity(
    artistId = this.id,
    name = this.name,
    albumCount = this.albumCount,
    coverArtId = this.coverArtId,
    artistImageUrl = this.artistImageUrl,
    starredAt = this.starredAt,
    userRating = this.userRating,
    sortName = this.sortName,
    musicBrainzId = this.musicBrainzId,
    lastFmUrl = this.lastFmUrl,
    roles = this.roles,
    biography = this.biography,
    similarArtistIds = this.similarArtistIds
)
