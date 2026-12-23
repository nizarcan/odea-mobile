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
import kotlinx.coroutines.flow.Flow
import io.github.nizarcan.odea.database.entity.AlbumEntity
import io.github.nizarcan.odea.database.entity.SongEntity
import io.github.nizarcan.odea.database.relation.AlbumWithSongs
import io.github.nizarcan.odea.util.Logger
import kotlin.time.Instant

@Dao
interface AlbumDao {
	@Transaction
	@RawQuery(observedEntities = [AlbumEntity::class, SongEntity::class])
	fun getAlbumsByQuery(query: RoomRawQuery): PagingSource<Int, AlbumWithSongs>

	@RawQuery
	suspend fun getAlbumIdsByQuery(query: RoomRawQuery): List<String>

	@RawQuery(observedEntities = [AlbumEntity::class])
	fun getAlbumLetterCounts(query: RoomRawQuery): Flow<List<LetterCount>>

	@Transaction
	@Query("SELECT COUNT(albumId) FROM AlbumEntity")
	suspend fun getAlbumCount(): Int

	@Transaction
	@Query("SELECT * FROM AlbumEntity WHERE albumId = :albumId LIMIT 1")
	suspend fun getAlbumById(albumId: String): AlbumWithSongs?

	@Query("SELECT * FROM AlbumEntity WHERE albumId = :albumId LIMIT 1")
	suspend fun getAlbumEntityById(albumId: String): AlbumEntity?

	@Query("SELECT * FROM AlbumEntity ORDER BY name COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getAlbumsPage(limit: Int, offset: Int): List<AlbumEntity>

	@Query("SELECT * FROM AlbumEntity ORDER BY createdAt DESC, name COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getNewestAlbumsPage(limit: Int, offset: Int): List<AlbumEntity>

	@Query("""
		SELECT * FROM AlbumEntity
		ORDER BY (
			(
				COALESCE(unicode(substr(albumId, 1, 1)), 0) * 31 +
				COALESCE(unicode(substr(albumId, 2, 1)), 0) * 131 +
				COALESCE(unicode(substr(albumId, 3, 1)), 0) * 137 +
				COALESCE(unicode(substr(albumId, 4, 1)), 0) * 149 +
				COALESCE(unicode(substr(albumId, 5, 1)), 0) * 151 +
				COALESCE(unicode(substr(albumId, 6, 1)), 0) * 157 +
				COALESCE(unicode(substr(albumId, 7, 1)), 0) * 163 +
				COALESCE(unicode(substr(albumId, 8, 1)), 0) * 167
			) * :seed
		) % 2147483647, albumId
		LIMIT :limit OFFSET :offset
	""")
	suspend fun getRandomAlbumsPage(seed: Int, limit: Int, offset: Int): List<AlbumEntity>

	@Query("SELECT * FROM AlbumEntity WHERE playCount != 0 ORDER BY playCount DESC, name COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getFrequentAlbumsPage(limit: Int, offset: Int): List<AlbumEntity>

	@Query("SELECT * FROM AlbumEntity WHERE starredAt IS NOT NULL ORDER BY starredAt DESC, name COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getStarredAlbumsPage(limit: Int, offset: Int): List<AlbumEntity>

	@Query("SELECT * FROM AlbumEntity WHERE artistId = :artistId ORDER BY year DESC, name COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getAlbumsByArtistId(artistId: String, limit: Int, offset: Int): List<AlbumEntity>

	@Query("UPDATE AlbumEntity SET lastPlayedAt = :lastPlayedAt WHERE albumId = :albumId")
	suspend fun setAlbumLastPlayedAt(albumId: String, lastPlayedAt: Instant?)

	@Query("""
		SELECT * FROM AlbumEntity WHERE lastPlayedAt IS NOT NULL
		ORDER BY lastPlayedAt DESC, albumId LIMIT 100
	""")
	suspend fun getRecentAlbums(): List<AlbumEntity>

	@Query("""
		SELECT albumId FROM AlbumEntity WHERE lastPlayedAt IS NOT NULL
		ORDER BY lastPlayedAt DESC, albumId LIMIT 100
	""")
	fun observeRecentAlbumIds(): Flow<List<String>>

	@Query("SELECT COUNT(albumId) FROM AlbumEntity")
	fun observeAlbumCount(): Flow<Int>

	@Query("""
		SELECT * FROM AlbumEntity ORDER BY name COLLATE NOCASE, albumId
		LIMIT :limit OFFSET :offset
	""")
	suspend fun getBrowsableAlbums(limit: Int, offset: Long): List<AlbumEntity>

	@Query("UPDATE AlbumEntity SET lastPlayedAt = NULL WHERE lastPlayedAt IS NOT NULL")
	suspend fun clearLastPlayedAt()

	@Query("SELECT EXISTS(SELECT 1 FROM AlbumEntity WHERE albumId = :albumId AND starredAt IS NOT NULL)")
	suspend fun isAlbumStarred(albumId: String): Boolean

	@Query("SELECT userRating FROM AlbumEntity WHERE albumId = :albumId")
	suspend fun getAlbumRating(albumId: String): Int?

	@Query("UPDATE AlbumEntity SET starredAt = :starredAt WHERE albumId = :albumId")
	suspend fun updateAlbumStarredAt(albumId: String, starredAt: Instant?)

	@Query("UPDATE AlbumEntity SET userRating = :userRating WHERE albumId = :albumId")
	suspend fun updateAlbumRating(albumId: String, userRating: Int?)

	@Transaction
	@Query("SELECT * FROM AlbumEntity WHERE artistId = :artistId ORDER BY year DESC")
	fun getAlbumsByArtist(artistId: String): Flow<List<AlbumWithSongs>>

	@Transaction
	@Query("SELECT * FROM AlbumEntity WHERE artistName = :artistName ORDER BY year DESC")
	fun getAlbumsByArtistName(artistName: String): Flow<List<AlbumWithSongs>>

	@Transaction
	@Query("SELECT * FROM AlbumEntity WHERE artistId = :artistId AND albumId != :albumId ORDER BY year DESC")
	fun getAlbumsByArtistExcluding(artistId: String, albumId: String): Flow<List<AlbumWithSongs>>

	@Query("SELECT * FROM AlbumEntity WHERE name LIKE '%' || :query || '%' COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun searchAlbumsPage(query: String, limit: Int, offset: Int): List<AlbumEntity>

	@Query("SELECT * FROM AlbumEntity WHERE name LIKE '%' || :query || '%' COLLATE NOCASE LIMIT :limit")
	suspend fun searchAlbumEntities(query: String, limit: Int = 50): List<AlbumEntity>

	@Transaction
	@Query("SELECT * FROM AlbumEntity WHERE name LIKE '%' || :query || '%' COLLATE NOCASE LIMIT :limit")
	suspend fun searchAlbumsList(query: String, limit: Int = 50): List<AlbumWithSongs>

	@Query("SELECT COUNT(*) FROM AlbumEntity WHERE name LIKE '%' || :query || '%' COLLATE NOCASE")
	suspend fun searchAlbumCount(query: String): Int

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	suspend fun insertAlbum(album: AlbumEntity)

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	suspend fun insertAlbums(albums: List<AlbumEntity>)

	@Insert(onConflict = OnConflictStrategy.IGNORE)
	suspend fun insertAlbumsIgnoringConflicts(albums: List<AlbumEntity>)

	@Query("DELETE FROM AlbumEntity WHERE albumId = :albumId")
	suspend fun deleteAlbum(albumId: String)

	@Query("DELETE FROM AlbumEntity WHERE albumId IN (:albumIds)")
	suspend fun deleteAlbumsByIds(albumIds: List<String>)

	@Query("DELETE FROM AlbumEntity")
	suspend fun clearAllAlbums()

	@Query("SELECT albumId FROM AlbumEntity")
	suspend fun getAllAlbumIds(): List<String>

	@Query("SELECT * FROM AlbumEntity WHERE albumId IN (:ids)")
	suspend fun getAlbumEntitiesByIds(ids: List<String>): List<AlbumEntity>

	@Transaction
	@Query("SELECT * FROM AlbumEntity WHERE albumId IN (:ids)")
	suspend fun getAlbumsByIds(ids: List<String>): List<AlbumWithSongs>

	@Transaction
	suspend fun deleteObsoleteAlbums(remoteIds: Set<String>) {
		val obsolete = getAllAlbumIds().filter { it !in remoteIds }
		if (obsolete.isEmpty()) return
		Logger.w("AlbumDao", "deleting ${obsolete.size} obsolete albums")
		obsolete.chunked(500).forEach { deleteAlbumsByIds(it) }
	}
}
