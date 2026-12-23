/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.navidrome

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainShare
import io.github.nizarcan.odea.domain.model.DomainShareItem
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.server.BulkSongServer
import io.github.nizarcan.odea.domain.server.MusicServer
import io.github.nizarcan.odea.domain.server.PlaylistCoverServer
import io.github.nizarcan.odea.domain.server.ServerException
import io.github.nizarcan.odea.domain.server.ShareServer
import io.github.nizarcan.odea.domain.server.navidrome.api.NavidromeClient
import kotlin.time.Clock
import kotlin.time.Instant

class NavidromeMusicServer(
	private val delegate: MusicServer,
	private val subsonicShares: ShareServer,
	bulkSongs: BulkSongServer,
	private val navidrome: NavidromeClient,
	private val baseUrl: String,
	private val username: String
) : MusicServer by delegate, BulkSongServer by bulkSongs, ShareServer, PlaylistCoverServer {
	private val detectionMutex = Mutex()
	@Volatile
	private var isNavidrome: Boolean? = null

	private suspend fun navidromeOrNull(): NavidromeClient? {
		val detected = isNavidrome ?: detectionMutex.withLock {
			isNavidrome ?: delegate.serverInfo()
				.type
				.equals("navidrome", ignoreCase = true)
				.also { isNavidrome = it }
		}

		return this.navidrome.takeIf { detected }
	}

	override suspend fun getAlbum(id: String): DomainAlbum = coroutineScope {
		val albumDeferred = async { delegate.getAlbum(id) }
		val pathsDeferred = async { navidromeOrNull()?.getAlbumSongPaths(id).orEmpty() }

		val album = albumDeferred.await()
		val paths = pathsDeferred.await()

		if (paths.isEmpty()) album else album.copy(
			songs = album.songs.map { song ->
				paths[song.id]?.let { song.copy(filePath = it) } ?: song
			}
		)
	}

	override suspend fun getSong(id: String): DomainSong {
		val subsonicSong = delegate.getSong(id)
		val realFilePath = navidromeOrNull()?.getSongFilePath(id)
			?: return subsonicSong

		return subsonicSong.copy(
			filePath = realFilePath
		)
	}

	override suspend fun getShares(): List<DomainShare> = subsonicShares.getShares()

	override suspend fun createShare(
		ids: List<String>,
		description: String?,
		expiresAt: Instant?,
		downloadable: Boolean
	): DomainShare {
		val client = navidromeOrNull()
			?: return subsonicShares.createShare(ids, description, expiresAt, downloadable)

		val id = client.createShare(ids, description, downloadable, expiresAt)

		return DomainShare(
			id = id,
			url = "${baseUrl.removeSuffix("/")}/share/$id",
			description = description,
			username = username,
			createdAt = Clock.System.now(),
			expiresAt = expiresAt,
			lastVisited = null,
			visitCount = 0,
			items = ids.map { DomainShareItem(id = it, coverArtId = null) }
		)
	}

	override suspend fun deleteShare(id: String) = subsonicShares.deleteShare(id)

	override suspend fun isImageAbsent(playlistId: String): Boolean {
		val client = navidromeOrNull() ?: throw ServerException("Only implemented for Navidrome servers")

		return client.getPlaylistInfo(playlistId).imageAbsent
	}

	override suspend fun uploadPlaylistCover(id: String, bytes: ByteArray, contentType: String?) {
		val client = navidromeOrNull()
			?: throw ServerException(
				"Playlist cover upload only works for Navidrome servers for now. Sorry."
			)

		client.uploadPlaylistCover(id, bytes)
	}

	override suspend fun removePlaylistCover(id: String) {
		val client = navidromeOrNull()
			?: throw ServerException(
				"Playlist cover removal only works for Navidrome servers for now. Sorry."
			)

		client.removePlaylistCover(id)
	}
}
