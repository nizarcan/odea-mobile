/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.core

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import io.github.nizarcan.odea.domain.model.DomainExplicitStatus
import io.github.nizarcan.odea.domain.model.DomainReplayGain
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.DomainSongArtist
import io.github.nizarcan.odea.domain.model.SongInfo
import kotlin.time.Duration

@Immutable
@Serializable
data class QueueSong(
	override val id: String,
	val title: String,
	val artistName: String?,
	override val albumTitle: String?,
	val albumId: String?,
	override val artists: List<DomainSongArtist>,
	val albumArtists: List<DomainSongArtist>,
	val duration: Duration,
	val coverArtId: String?,
	val filePath: String?,
	override val year: Int?,
	override val playCount: Int = 0,
	override val isExternal: Boolean = false,
	val explicitStatus: DomainExplicitStatus,
	val replayGain: DomainReplayGain? = null
) : SongInfo

fun DomainSong.toQueueSong() = QueueSong(
	id = id,
	title = title,
	artistName = artistName,
	albumTitle = albumTitle,
	albumId = albumId,
	artists = artists,
	albumArtists = albumArtists,
	duration = duration,
	coverArtId = coverArtId,
	filePath = filePath,
	year = year,
	playCount = playCount,
	isExternal = isExternal,
	explicitStatus = explicitStatus,
	replayGain = replayGain
)


fun QueueSong.toDomainSong() = DomainSong(
	id = id,
	title = title,
	artistName = artistName,
	artistId = "",
	albumTitle = albumTitle,
	albumId = albumId,
	parentId = null,
	comment = null,
	trackNumber = null,
	discNumber = null,
	isrc = emptyList(),
	year = year,
	genre = null,
	genres = emptyList(),
	moods = emptyList(),
	duration = duration,
	bpm = null,
	contributors = emptyList(),
	playCount = playCount,
	userRating = null,
	averageRating = null,
	bitRate = null,
	bitDepth = null,
	sampleRate = null,
	audioChannelCount = null,
	replayGain = replayGain,
	fileSize = 0,
	fileExtension = null,
	mimeType = null,
	filePath = filePath,
	starredAt = null,
	coverArtId = coverArtId,
	musicBrainzId = null,
	explicitStatus = explicitStatus,
	artists = artists,
	albumArtists = albumArtists,
	isExternal = isExternal
)
