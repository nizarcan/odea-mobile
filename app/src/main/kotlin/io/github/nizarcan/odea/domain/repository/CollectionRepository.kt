/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.database.dao.PlaylistDao
import io.github.nizarcan.odea.database.dao.SongDao
import io.github.nizarcan.odea.database.mapper.toDomainModel
import io.github.nizarcan.odea.database.mapper.toEntity
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainAlbumInfo
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.DomainSongCollection

class CollectionRepository(
	private val albumDao: AlbumDao,
	private val playlistDao: PlaylistDao,
	private val songDao: SongDao,
	private val dbRepository: DbRepository,
	private val sessionManager: SessionManager
) {
	suspend fun getLocalData(collectionId: String): DomainSongCollection {
		return albumDao.getAlbumById(collectionId)?.toDomainModel()
			?: playlistDao.getPlaylistById(collectionId)?.toDomainModel()
			?: error("Collection ID $collectionId is neither a known album or playlist")
	}

	private suspend fun refreshLocalData(collection: DomainSongCollection): DomainSongCollection {
		when (collection) {
			is DomainAlbum -> {
				val album = sessionManager.api.getAlbum(collection.id)
				songDao.updateSongsByAlbumId(album.id, album.songs.map { it.toEntity() })
				albumDao.insertAlbum(album.toEntity())
			}

			is DomainPlaylist -> {
				val playlist = sessionManager.api.getPlaylist(collection.id)
				playlistDao.insertPlaylist(playlist.toEntity())
				dbRepository.savePlaylistSongs(playlist)
			}
		}
		return getLocalData(collection.id)
	}

	suspend fun getCollection(
		fullRefresh: Boolean,
		collectionId: String
	): DomainSongCollection {
		val localData = getLocalData(collectionId)
		return if (fullRefresh) {
			refreshLocalData(localData)
		} else {
			localData
		}
	}

	fun getOtherAlbums(artistId: String, albumId: String) = albumDao
		.getAlbumsByArtistExcluding(artistId, albumId)
		.map { it.map { album -> album.toDomainModel() } }

	suspend fun getSongById(songId: String) = songDao
		.getSongById(songId)
		?.toDomainModel()

	/** Navidrome only reports made up paths while syncing, the real one takes a request per song. */
	suspend fun getServerFilePath(songId: String): String? =
		sessionManager.api.getSong(songId).filePath

	suspend fun getAlbumInfo(albumId: String): DomainAlbumInfo {
		return sessionManager.api.getAlbumInfo(albumId)
	}

	suspend fun removeSongFromPlaylist(playlistId: String, position: Int) {
		sessionManager.api.updatePlaylist(
			id = playlistId,
			songIndicesToRemove = listOf(position)
		)
	}

	fun getPagedPlaylistSongs(playlistId: String): Flow<PagingData<DomainSong>> {
		return Pager(
			config = PagingConfig(
				pageSize = 20,
				prefetchDistance = 10
			),
			pagingSourceFactory = {
				songDao.getPagedSongsByPlaylistId(playlistId)
			}
		).flow.map { pagingData -> pagingData.map { it.toDomainModel() } }
	}
}
