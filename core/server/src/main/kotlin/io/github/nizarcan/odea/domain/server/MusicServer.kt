/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server

import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainAlbumInfo
import io.github.nizarcan.odea.domain.model.DomainAlbumListType
import io.github.nizarcan.odea.domain.model.DomainArtist
import io.github.nizarcan.odea.domain.model.DomainArtistInfo
import io.github.nizarcan.odea.domain.model.DomainBookProgress
import io.github.nizarcan.odea.domain.model.DomainChatMessage
import io.github.nizarcan.odea.domain.model.DomainGenre
import io.github.nizarcan.odea.domain.model.DomainPlaybackState
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.domain.model.DomainRadio
import io.github.nizarcan.odea.domain.model.DomainSearchResult
import io.github.nizarcan.odea.domain.model.DomainShare
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.DomainUser
import io.github.nizarcan.odea.domain.model.ListeningDeviceInfo
import io.github.nizarcan.odea.domain.model.ListeningSession
import io.github.nizarcan.odea.domain.model.ServerLyrics
import io.github.nizarcan.odea.domain.model.audiobook.DomainAudiobookSearchResult
import io.github.nizarcan.odea.domain.model.audiobook.DomainAudiobookLibrary
import io.github.nizarcan.odea.domain.model.audiobook.DomainAudiobookShelf
import io.github.nizarcan.odea.domain.model.audiobook.DomainSeries
import kotlin.time.Duration
import kotlin.time.Instant

interface MusicServer {
	suspend fun ping(): ServerStatus

	suspend fun serverInfo(): ServerInfo

	suspend fun currentUser(): DomainUser

	suspend fun getAlbums(
		type: DomainAlbumListType,
		size: Int = 10,
		offset: Int = 0
	): List<DomainAlbum>

	suspend fun getAlbum(id: String): DomainAlbum

	suspend fun getSong(id: String): DomainSong

	suspend fun getArtists(): List<DomainArtist>

	suspend fun getArtistInfo(id: String): DomainArtistInfo

	suspend fun getAlbumInfo(id: String): DomainAlbumInfo

	suspend fun getGenres(): List<DomainGenre>

	suspend fun getPlaylists(): List<DomainPlaylist>

	suspend fun getPlaylist(id: String): DomainPlaylist

	suspend fun getSimilarSongs(id: String, count: Int = 50): List<DomainSong>

	suspend fun search(query: String): DomainSearchResult

	suspend fun getLyrics(songId: String): ServerLyrics?

	suspend fun star(id: String)

	suspend fun unstar(id: String)

	suspend fun setRating(id: String, rating: Int)

	suspend fun scrobble(
		id: String,
		submission: Boolean = true,
		time: Instant? = null
	)

	suspend fun reportPlayback(
		id: String,
		positionMs: Long,
		state: DomainPlaybackState,
		playbackRate: Float = 1f
	)

	suspend fun createPlaylist(name: String, songIds: List<String>): DomainPlaylist

	suspend fun updatePlaylist(
		id: String,
		name: String? = null,
		comment: String? = null,
		public: Boolean? = null,
		songIdsToAdd: List<String> = emptyList(),
		songIndicesToRemove: List<Int> = emptyList()
	)

	suspend fun deletePlaylist(id: String)

	suspend fun getPlaybackStreamUrl(
		id: String,
		bitrateKbps: Int = 0,
		format: String? = null,
		skipTranscodeDecisions: Boolean = false
	): String

	fun getCoverArtUrl(id: String, size: String? = null): String

	/**
	 * Rewrites an existing cover art URL so the server can render it for a display size of
	 * [sizePx] pixels. Returns `null` when the server cannot resize covers, in which case callers
	 * fall back to the generic `size` query parameter.
	 */
	fun resizeCoverArtUrl(url: String, sizePx: Int): String? = null

	suspend fun getCoverArt(id: String, size: String? = null): ByteArray

	fun getAvatarUrl(username: String): String?

	fun parseResponseError(contentType: String?, body: String): ServerException?
}

/**
 * Optional capability for servers that store audiobook listening progress at book level.
 */
interface ProgressServer {
	/** Returns `null` when the book has no progress yet. */
	suspend fun getProgress(albumId: String): DomainBookProgress?

	suspend fun getAllProgress(): List<DomainBookProgress>

	suspend fun updateProgress(
		albumId: String,
		currentTime: Duration,
		duration: Duration,
		isFinished: Boolean
	)

	/**
	 * Starts a server side listening session, used for listening statistics. [currentTime] is the
	 * position the server has saved for the book, which can be used for resume.
	 */
	suspend fun startListeningSession(
		albumId: String,
		deviceInfo: ListeningDeviceInfo
	): ListeningSession

	suspend fun syncListeningSession(
		sessionId: String,
		currentTime: Duration,
		timeListened: Duration,
		duration: Duration
	)

	suspend fun closeListeningSession(
		sessionId: String,
		currentTime: Duration,
		timeListened: Duration
	)
}

/**
 * Optional capability for servers that expose an audiobook library model (Audiobookshelf).
 */
interface AudiobookServer {
	/** All libraries of the server, including their media type. */
	suspend fun getLibraries(): List<DomainAudiobookLibrary>

	/** Personalised home shelves of the primary book library. */
	suspend fun getPersonalizedShelves(): List<DomainAudiobookShelf>

	/** All series of the primary book library, with their books and sequence numbers. */
	suspend fun getSeries(): List<DomainSeries>

	/** Server search across books, authors, series and narrators. */
	suspend fun searchAudiobooks(query: String): DomainAudiobookSearchResult

	suspend fun markFinished(albumId: String, duration: Duration)

	suspend fun markUnfinished(albumId: String, duration: Duration)
}

/**
 * Optional capability for servers that can page through every song without going through albums.
 */
interface BulkSongServer {
	/** Throws when the connected server does not support it, callers then fetch songs per album. */
	suspend fun getSongs(size: Int, offset: Int): List<DomainSong>
}

interface ChatServer {
	suspend fun getChatMessages(): List<DomainChatMessage>

	suspend fun addChatMessage(message: String)
}

interface ShareServer {
	suspend fun getShares(): List<DomainShare>

	suspend fun createShare(
		ids: List<String>,
		description: String? = null,
		expiresAt: Instant? = null,
		downloadable: Boolean = false
	): DomainShare

	suspend fun deleteShare(id: String)
}

interface RadioServer {
	suspend fun getRadioStations(): List<DomainRadio>

	suspend fun createRadioStation(name: String, streamUrl: String, homepageUrl: String? = null)

	suspend fun updateRadioStation(
		id: String,
		name: String,
		streamUrl: String,
		homepageUrl: String? = null
	)

	suspend fun deleteRadioStation(id: String)
}

// this is probably very subject to change later
interface PlaylistCoverServer {
	suspend fun isImageAbsent(playlistId: String): Boolean

	suspend fun uploadPlaylistCover(id: String, bytes: ByteArray, contentType: String?)

	suspend fun removePlaylistCover(id: String)
}
