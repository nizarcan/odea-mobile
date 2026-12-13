/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.domain.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import ncan.skald.database.dao.AlbumDao
import ncan.skald.database.dao.ArtistDao
import ncan.skald.database.dao.PlaylistDao
import ncan.skald.database.dao.SongDao
import ncan.skald.database.mapper.toDomainModel
import ncan.skald.database.mapper.toEntity
import ncan.skald.domain.manager.session.connectivity.ReachabilityFlow
import ncan.skald.domain.manager.session.SessionManager
import ncan.skald.util.Logger

class SearchRepository(
	private val albumDao: AlbumDao,
	private val artistDao: ArtistDao,
	private val songDao: SongDao,
	private val playlistDao: PlaylistDao,
	private val sessionManager: SessionManager,
	reachability: ReachabilityFlow
) {
	val isReachable = reachability.isReachable

	suspend fun search(query: String): List<Any> {
		return if (isReachable.value) {
			try {
				val data = sessionManager.api.search(query)

				if (data.albums.isNotEmpty()) {
					albumDao.insertAlbumsIgnoringConflicts(data.albums.map { it.toEntity() })
				}
				if (data.artists.isNotEmpty()) {
					artistDao.insertArtistsIgnoringConflicts(data.artists.map { it.toEntity() })
				}
				if (data.songs.isNotEmpty()) {
					songDao.insertSongsIgnoringConflicts(data.songs.map { it.toEntity() })
				}

				val albumIds = data.albums.map { it.id }
				val artistIds = data.artists.map { it.id }
				val songIds = data.songs.map { it.id }

				val albumOrder = albumIds.withIndex().associate { (i, id) -> id to i }
				val artistOrder = artistIds.withIndex().associate { (i, id) -> id to i }
				val songOrder = songIds.withIndex().associate { (i, id) -> id to i }

				coroutineScope {
					val albumsDeferred = async {
						if (albumIds.isEmpty()) emptyList()
						else albumDao.getAlbumEntitiesByIds(albumIds)
							.map { it.toDomainModel() }
							.sortedBy { albumOrder[it.id] }
					}
					val artistsDeferred = async {
						if (artistIds.isEmpty()) emptyList()
						else artistDao.getArtistsByIds(artistIds)
							.map { it.toDomainModel() }
							.sortedBy { artistOrder[it.id] }
					}
					val songsDeferred = async {
						if (songIds.isEmpty()) emptyList()
						else songDao.getSongsByIds(songIds)
							.map { it.toDomainModel() }
							.sortedBy { songOrder[it.id] }
					}
					val playlistsDeferred = async {
						playlistDao.searchPlaylistEntities(query, SEARCH_LIMIT)
							.map { it.toDomainModel() }
					}

					albumsDeferred.await() +
						artistsDeferred.await() +
						songsDeferred.await() +
						playlistsDeferred.await()
				}
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				Logger.e(
					"SearchRepository",
					"Online search failed despite network connection, falling back to local DB",
					e
				)
				performLocalSearch(query)
			}
		} else {
			Logger.i("SearchRepository", "Device offline, performing local search.")
			performLocalSearch(query)
		}
	}

	private suspend fun performLocalSearch(query: String): List<Any> = coroutineScope {
		val albumsDeferred = async {
			albumDao.searchAlbumEntities(query, SEARCH_LIMIT).map { it.toDomainModel() }
		}
		val artistsDeferred = async {
			artistDao.searchArtistsList(query, SEARCH_LIMIT).map { it.toDomainModel() }
		}
		val songsDeferred = async {
			songDao.searchSongsList(query, SEARCH_LIMIT).map { it.toDomainModel() }
		}
		val playlistsDeferred = async {
			playlistDao.searchPlaylistEntities(query, SEARCH_LIMIT).map { it.toDomainModel() }
		}

		albumsDeferred.await() +
			artistsDeferred.await() +
			songsDeferred.await() +
			playlistsDeferred.await()
	}

	private companion object {
		const val SEARCH_LIMIT = 50
	}
}
