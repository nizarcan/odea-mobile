/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.dao

import androidx.paging.PagingSource
import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.RawQuery
import androidx.room3.RoomRawQuery
import androidx.room3.Transaction
import io.github.nizarcan.odea.database.entity.GenreEntity
import io.github.nizarcan.odea.database.relation.GenreWithCovers
import io.github.nizarcan.odea.util.Logger

@Dao
interface GenreDao {
	@RawQuery
	fun getGenresByQuery(query: RoomRawQuery): PagingSource<Int, GenreWithCovers>

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	suspend fun insertGenres(genres: List<GenreEntity>)

	@Query("DELETE FROM GenreEntity WHERE genreName = :genreName")
	suspend fun deleteGenre(genreName: String)

	@Query("DELETE FROM GenreEntity WHERE genreName IN (:genreNames)")
	suspend fun deleteGenresByNames(genreNames: List<String>)

	@Query("DELETE FROM GenreEntity")
	suspend fun clearAllGenres()

	@Query("SELECT genreName FROM GenreEntity")
	suspend fun getAllGenreNames(): List<String>

	@Transaction
	suspend fun deleteObsoleteGenres(remoteNames: Set<String>) {
		val obsolete = getAllGenreNames().filter { it !in remoteNames }
		if (obsolete.isEmpty()) return
		Logger.w("GenreDao", "deleting ${obsolete.size} obsolete genres")
		obsolete.chunked(500).forEach { deleteGenresByNames(it) }
	}
}
