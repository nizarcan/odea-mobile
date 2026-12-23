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
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow
import io.github.nizarcan.odea.database.entity.PlayableSongRow
import io.github.nizarcan.odea.database.entity.PlaylistEntity
import io.github.nizarcan.odea.database.entity.PlaylistSongCrossRef
import io.github.nizarcan.odea.database.entity.SongEntity
import io.github.nizarcan.odea.database.relation.PlaylistWithSongs
import io.github.nizarcan.odea.util.Logger

@Dao
interface PlaylistDao {
	@Transaction
	@RawQuery(observedEntities = [PlaylistEntity::class, PlaylistSongCrossRef::class, SongEntity::class])
	fun getPlaylistsByQuery(query: RoomRawQuery): PagingSource<Int, PlaylistWithSongs>

	@RawQuery
	suspend fun getPlaylistIdsByQuery(query: RoomRawQuery): List<String>

	@Transaction
	@Query("SELECT * FROM PlaylistEntity WHERE playlistId IN (:ids)")
	suspend fun getPlaylistsByIds(ids: List<String>): List<PlaylistWithSongs>

	@Query("""
		SELECT * FROM PlaylistEntity
		WHERE (:owner IS NULL OR owner IS NULL OR owner = :owner COLLATE NOCASE)
		ORDER BY name COLLATE NOCASE LIMIT :limit OFFSET :offset
	""")
	suspend fun getPlaylistsPage(limit: Int, offset: Int, owner: String? = null): List<PlaylistEntity>

	@Query("SELECT COUNT(*) FROM PlaylistEntity")
	suspend fun getPlaylistCount(): Int

	@Query("SELECT COUNT(*) FROM PlaylistEntity WHERE (:owner IS NULL OR owner IS NULL OR owner = :owner COLLATE NOCASE)")
	fun observePlaylistCount(owner: String? = null): Flow<Int>

	@Upsert
	suspend fun insertPlaylist(playlist: PlaylistEntity)

	@Upsert
	suspend fun insertPlaylists(playlists: List<PlaylistEntity>)

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	suspend fun insertPlaylistSongCrossRefs(crossRefs: List<PlaylistSongCrossRef>)

	@Transaction
	@Query("SELECT * FROM PlaylistEntity WHERE playlistId = :playlistId LIMIT 1")
	suspend fun getPlaylistById(playlistId: String): PlaylistWithSongs?

	@Query("SELECT * FROM PlaylistEntity WHERE playlistId = :playlistId LIMIT 1")
	suspend fun getPlaylistEntityById(playlistId: String): PlaylistEntity?

	@Query("DELETE FROM PlaylistEntity WHERE playlistId = :playlistId")
	suspend fun deletePlaylist(playlistId: String)

	@Query("DELETE FROM PlaylistEntity WHERE playlistId IN (:playlistIds)")
	suspend fun deletePlaylistsByIds(playlistIds: List<String>)

	@Query("DELETE FROM PlaylistSongCrossRef WHERE playlistId = :playlistId")
	suspend fun deletePlaylistSongCrossRefs(playlistId: String)

	@Transaction
	suspend fun replacePlaylistSongs(playlistId: String, crossRefs: List<PlaylistSongCrossRef>) {
		deletePlaylistSongCrossRefs(playlistId)
		insertPlaylistSongCrossRefs(crossRefs)
	}

	@Query("DELETE FROM PlaylistEntity")
	suspend fun clearAllPlaylists()

	@Query("SELECT playlistId FROM PlaylistEntity")
	suspend fun getAllPlaylistIds(): List<String>

	@Query("SELECT * FROM PlaylistEntity WHERE name LIKE '%' || :query || '%' COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun searchPlaylistsPage(query: String, limit: Int, offset: Int): List<PlaylistEntity>

	@Query("""
		SELECT * FROM PlaylistEntity
		WHERE name LIKE '%' || :query || '%' COLLATE NOCASE
		AND (:owner IS NULL OR owner IS NULL OR owner = :owner COLLATE NOCASE)
		LIMIT :limit
	""")
	suspend fun searchPlaylistEntities(
		query: String,
		limit: Int = 50,
		owner: String? = null
	): List<PlaylistEntity>

	@Transaction
	@Query("SELECT * FROM PlaylistEntity WHERE name LIKE '%' || :query || '%' COLLATE NOCASE LIMIT :limit")
	suspend fun searchPlaylistsList(query: String, limit: Int = 50): List<PlaylistWithSongs>

	@Query("SELECT COUNT(*) FROM PlaylistEntity WHERE name LIKE '%' || :query || '%' COLLATE NOCASE")
	suspend fun searchPlaylistCount(query: String): Int

	@Query("SELECT songId FROM PlaylistSongCrossRef WHERE playlistId = :playlistId")
	suspend fun getPlaylistSongIds(playlistId: String): List<String>

	@Query("""
		SELECT s.* FROM SongEntity s
		INNER JOIN PlaylistSongCrossRef ps ON s.songId = ps.songId
		WHERE ps.playlistId = :playlistId
		ORDER BY ps.position ASC
		LIMIT :limit OFFSET :offset
	""")
	suspend fun getPlaylistSongs(playlistId: String, limit: Int, offset: Int): List<io.github.nizarcan.odea.database.entity.SongEntity>

	@Query("""
		SELECT s.songId, s.title, s.artistName, s.albumTitle, s.belongsToAlbumId AS albumId, s.coverArtId, s.duration, s.filePath, s.artists, s.albumArtists
		FROM SongEntity s
		INNER JOIN PlaylistSongCrossRef ps ON s.songId = ps.songId
		WHERE ps.playlistId = :playlistId
		ORDER BY ps.position ASC
		LIMIT :limit OFFSET :offset
	""")
	suspend fun getPlaylistPlayableSongs(
		playlistId: String,
		limit: Int,
		offset: Int
	): List<PlayableSongRow>

	@Transaction
	suspend fun deleteObsoletePlaylists(remoteIds: Set<String>) {
		val obsolete = getAllPlaylistIds().filter { it !in remoteIds && !it.startsWith("local_") }
		if (obsolete.isEmpty()) return
		Logger.w("PlaylistDao", "deleting ${obsolete.size} obsolete playlists")
		obsolete.chunked(500).forEach { deletePlaylistsByIds(it) }
	}
}
