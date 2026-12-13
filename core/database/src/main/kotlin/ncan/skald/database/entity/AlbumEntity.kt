/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.database.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import ncan.skald.domain.model.DomainChapter
import kotlin.time.Duration
import kotlin.time.Instant

@Entity(
	indices = [
		Index(value = ["artistId"]),
		Index(value = ["starredAt"]),
		Index(value = ["lastPlayedAt"]),
		Index(value = ["createdAt"]),
		Index(value = ["playCount"]),
		Index(value = ["artistName"]),
		Index(value = ["year"]),
		Index(value = ["name"]),
		Index(value = ["genre"])
	]
)
data class AlbumEntity(
	@PrimaryKey val albumId: String,
	val name: String?,
	val artistName: String?,
	val artistId: String,
	val displayArtist: String?,
	val year: Int?,
	val coverArtId: String?,
	val genre: String?,
	val genres: List<String>,
	val songCount: Int,
	val duration: Duration?,
	val createdAt: Instant,
	val starredAt: Instant?,
	val lastPlayedAt: Instant?,
	val playCount: Int = 0,
	val userRating: Int?,
	val version: String?,
	val musicBrainzId: String?,
	val chapters: List<DomainChapter>? = null,
	val isExternal: Boolean
)
