/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model

import androidx.compose.runtime.Immutable
import io.github.nizarcan.odea.domain.model.audiobook.DomainBookMetadata
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Instant

@Immutable
@Serializable
data class DomainAlbum(
	override val id: String,
	override val name: String?,
	val artistName: String?,
	val artistId: String,
	val displayArtist: String?,
	val year: Int?,
	override val coverArtId: String?,
	val genre: String?,
	val genres: List<String>,
	override val songCount: Int,
	override val duration: Duration?,
	val createdAt: Instant,
	val starredAt: Instant?,
	val lastPlayedAt: Instant?,
	val playCount: Int = 0,
	val userRating: Int?,
	val version: String?,
	val musicBrainzId: String?,
	override val songs: List<DomainSong>,
	val chapters: List<DomainChapter> = emptyList(),
	/** Audiobook specific metadata (Audiobookshelf books only). */
	val bookMetadata: DomainBookMetadata? = null,
	val isExternal: Boolean = false
) : DomainSongCollection
