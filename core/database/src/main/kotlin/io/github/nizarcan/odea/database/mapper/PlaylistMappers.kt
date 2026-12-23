/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.mapper

import io.github.nizarcan.odea.database.entity.PlaylistEntity
import io.github.nizarcan.odea.database.relation.PlaylistWithSongs
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.domain.model.DomainSong

fun PlaylistEntity.toDomainModel(songs: List<DomainSong> = emptyList()) = DomainPlaylist(
	id = this.playlistId,
	name = this.name,
	owner = this.owner,
	comment = this.comment,
	coverArtId = this.coverArtId,
	songCount = this.songCount,
	duration = this.duration,
	createdAt = this.createdAt,
	modifiedAt = this.modifiedAt,
	public = this.public,
	readOnly = this.readOnly,
	allowedUsers = this.allowedUsers,
	validUntil = this.validUntil,
	songs = songs
)

fun PlaylistWithSongs.toDomainModel() = playlist.toDomainModel(
	songs = songs
		.sortedBy { it.crossRef.position }
		.map { it.song.toDomainModel() }
)

fun DomainPlaylist.toEntity() = PlaylistEntity(
    playlistId = id,
    name = name,
    owner = owner,
    comment = comment,
    coverArtId = coverArtId,
    songCount = songCount,
    duration = duration,
    createdAt = createdAt,
    modifiedAt = modifiedAt,
    public = public,
    readOnly = readOnly,
    allowedUsers = allowedUsers,
    validUntil = validUntil
)
