/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.repository

import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import io.github.nizarcan.odea.database.dao.PlaylistDao
import io.github.nizarcan.odea.database.mapper.toDomainModel
import io.github.nizarcan.odea.database.paging.createPagedFlow
import io.github.nizarcan.odea.database.query.toSqlQuery
import io.github.nizarcan.odea.domain.manager.session.PlaylistVisibility
import io.github.nizarcan.odea.domain.model.DomainFilter
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.domain.model.DomainPlaylistListType
import io.github.nizarcan.odea.domain.sync.SyncCoordinator

class PlaylistRepository(
	private val playlistDao: PlaylistDao,
	private val dbRepository: DbRepository,
	private val syncCoordinator: SyncCoordinator,
	private val playlistVisibility: PlaylistVisibility
) {
	private suspend fun getLocalData(
		listType: DomainPlaylistListType,
		reversed: Boolean,
		filters: Set<DomainFilter> = emptySet()
	): Flow<PagingData<DomainPlaylist>> {
		val owner = playlistVisibility.owner
		return createPagedFlow(
			isRandom = (listType == DomainPlaylistListType.Random),
			getRandomIds = {
				playlistDao.getPlaylistIdsByQuery(
					listType.toSqlQuery(filters = filters, idsOnly = true, owner = owner)
				)
			},
			getEntityId = { it.playlist.playlistId },
			fetchByIds = playlistDao::getPlaylistsByIds,
			getStandardQuery = {
				playlistDao.getPlaylistsByQuery(listType.toSqlQuery(reversed, filters, owner = owner))
			},
			toDomain = { it.toDomainModel() }
		)
	}

	private suspend fun refreshLocalData(
		listType: DomainPlaylistListType,
		reversed: Boolean,
		filters: Set<DomainFilter> = emptySet()
	): Flow<PagingData<DomainPlaylist>> {
		syncCoordinator.joinRunningFullSync()?.let { result ->
			result.getOrThrow()
			return getLocalData(listType, reversed, filters)
		}

		val playlists = dbRepository.syncPlaylists().getOrThrow()
		dbRepository.syncPlaylistSongs(playlists).getOrThrow()
		return getLocalData(listType, reversed, filters)
	}

	/** The synced playlists songs can be added to. Ones the server does not know yet are left out. */
	suspend fun getEditablePlaylists(fullRefresh: Boolean): List<DomainPlaylist> {
		if (!fullRefresh) {
			localEditablePlaylists().takeIf { it.isNotEmpty() }?.let { return it }
		}
		(syncCoordinator.joinRunningFullSync() ?: dbRepository.syncPlaylists()).getOrThrow()
		return localEditablePlaylists()
	}

	private suspend fun localEditablePlaylists() = playlistDao
		.getPlaylistsPage(limit = Int.MAX_VALUE, offset = 0, owner = playlistVisibility.owner)
		.filterNot { it.playlistId.startsWith("local_") }
		.map { it.toDomainModel() }

	suspend fun getPlaylists(
		fullRefresh: Boolean,
		listType: DomainPlaylistListType,
		reversed: Boolean,
		filters: Set<DomainFilter> = emptySet()
	): Flow<PagingData<DomainPlaylist>> {
		val localData = getLocalData(listType, reversed, filters)
		return if (fullRefresh) {
			refreshLocalData(listType, reversed, filters)
		} else {
			localData
		}
	}
}
