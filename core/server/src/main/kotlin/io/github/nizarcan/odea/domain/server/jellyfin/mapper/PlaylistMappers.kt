/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.jellyfin.mapper

import org.jellyfin.sdk.model.api.BaseItemDto
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.domain.model.DomainSong
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

fun BaseItemDto.toDomainPlaylist(songs: List<DomainSong> = emptyList()): DomainPlaylist {
	val playlistId = id.toString()
	val durationMs = runTimeTicks?.let { it / 10_000L } ?: 0L

	return DomainPlaylist(
		id = playlistId,
		name = name ?: "Playlist",
		owner = null,
		comment = overview,
		coverArtId = playlistId,
		songCount = childCount ?: recursiveItemCount ?: songs.size,
		duration = durationMs.milliseconds,
		createdAt = Instant.fromEpochMilliseconds(0),
		modifiedAt = Instant.fromEpochMilliseconds(0),
		public = true,
		readOnly = false,
		allowedUsers = emptyList(),
		validUntil = null,
		songs = songs
	)
}
