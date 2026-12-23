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
import io.github.nizarcan.odea.database.dao.GenreDao
import io.github.nizarcan.odea.database.mapper.toDomainModel
import io.github.nizarcan.odea.database.query.toGenreSqlQuery
import io.github.nizarcan.odea.domain.model.DomainGenre
import io.github.nizarcan.odea.domain.sync.SyncCoordinator

class GenreRepository(
	private val genreDao: GenreDao,
	private val dbRepository: DbRepository,
	private val syncCoordinator: SyncCoordinator
) {
	private fun getLocalData(): Flow<PagingData<DomainGenre>> {
		return Pager(
			config = PagingConfig(
				pageSize = 20,
				maxSize = 100
			),
			pagingSourceFactory = {
				genreDao.getGenresByQuery(toGenreSqlQuery())
			}
		).flow.map { data -> data.map { it.toDomainModel() } }
	}

	private suspend fun refreshLocalData(): Flow<PagingData<DomainGenre>> {
		(syncCoordinator.joinRunningFullSync() ?: dbRepository.syncGenres()).getOrThrow()
		return getLocalData()
	}

	suspend fun getGenres(
		fullRefresh: Boolean
	): Flow<PagingData<DomainGenre>> {
		val localData = getLocalData()
		return if (fullRefresh) {
			refreshLocalData()
		} else {
			localData
		}
	}
}
