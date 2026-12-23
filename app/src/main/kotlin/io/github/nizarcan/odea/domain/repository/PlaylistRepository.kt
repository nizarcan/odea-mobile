/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.repository

import androidx.paging.PagingData
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
		val semaphore = Semaphore(8)
		coroutineScope {
			playlists.map { playlist ->
				async {
					semaphore.withPermit {
						dbRepository.syncPlaylistSongs(playlist.playlistId).getOrThrow()
					}
				}
			}.awaitAll()
		}
		return getLocalData(listType, reversed, filters)
	}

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
