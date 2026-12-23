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
import io.github.nizarcan.odea.database.entity.SongEntity
import io.github.nizarcan.odea.util.Logger
import kotlin.time.Instant

data class AlbumPlayStatsRow(
	val albumId: String,
	val playCount: Int,
	val listeningTimeMs: Long
)

data class ArtistPlayStatsRow(
	val artistId: String,
	val playCount: Int,
	val listeningTimeMs: Long
)

@Dao
interface SongDao {
	@RawQuery
	fun getPagedSongsByQuery(query: RoomRawQuery): PagingSource<Int, SongEntity>

	@Query("""
		SELECT s.* FROM SongEntity s
		INNER JOIN PlaylistSongCrossRef ps ON s.songId = ps.songId
		WHERE ps.playlistId = :playlistId
		ORDER BY ps.position ASC
	""")
	fun getPagedSongsByPlaylistId(playlistId: String): PagingSource<Int, SongEntity>

	@RawQuery
	suspend fun getSongIdsByQuery(query: RoomRawQuery): List<String>

	@Query("SELECT * FROM SongEntity WHERE songId = :songId LIMIT 1")
	suspend fun getSongById(songId: String): SongEntity?

	@Query("SELECT songId, title, artistName, albumTitle, belongsToAlbumId AS albumId, coverArtId, duration, filePath, artists, albumArtists FROM SongEntity WHERE songId = :songId LIMIT 1")
	suspend fun getPlayableSongById(songId: String): PlayableSongRow?

	@Query("SELECT * FROM SongEntity ORDER BY artistName COLLATE NOCASE, albumTitle COLLATE NOCASE, discNumber, trackNumber, title COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getSongsPage(limit: Int, offset: Int): List<SongEntity>

	@Query("SELECT songId, title, artistName, albumTitle, belongsToAlbumId AS albumId, coverArtId, duration, filePath, artists, albumArtists FROM SongEntity ORDER BY artistName COLLATE NOCASE, albumTitle COLLATE NOCASE, discNumber, trackNumber, title COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getPlayableSongsPage(limit: Int, offset: Int): List<PlayableSongRow>

	@Query("SELECT * FROM SongEntity WHERE starredAt IS NOT NULL ORDER BY starredAt DESC, title COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getStarredSongsPage(limit: Int, offset: Int): List<SongEntity>

	@Query("SELECT songId, title, artistName, albumTitle, belongsToAlbumId AS albumId, coverArtId, duration, filePath, artists, albumArtists FROM SongEntity WHERE starredAt IS NOT NULL ORDER BY starredAt DESC, title COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun getStarredPlayableSongsPage(limit: Int, offset: Int): List<PlayableSongRow>

	@Query("SELECT COUNT(*) FROM SongEntity")
	suspend fun getSongCount(): Int

	@Upsert
	suspend fun insertSong(song: SongEntity)

	@Upsert
	suspend fun insertSongs(songs: List<SongEntity>)

	@Insert(onConflict = OnConflictStrategy.IGNORE)
	suspend fun insertSongsIgnoringConflicts(songs: List<SongEntity>)

	@Query("SELECT SUM(playCount) FROM SongEntity")
	fun getTotalPlayCount(): Flow<Int?>

	@Query("SELECT SUM(duration * playCount) FROM SongEntity")
	fun getTotalListeningTime(): Flow<Long?>

	@Query("SELECT * FROM SongEntity WHERE playCount > 0 ORDER BY (duration * playCount) DESC LIMIT :limit")
	fun getTopSongs(limit: Int): Flow<List<SongEntity>>

	@Query("SELECT * FROM SongEntity WHERE starredAt IS NOT NULL")
	fun getStarredSongs(): Flow<List<SongEntity>>

	@Query("SELECT COUNT(*) FROM SongEntity WHERE starredAt IS NOT NULL")
	fun getStarredSongsCount(): Flow<Int>

	@Query("""
		SELECT
			belongsToAlbumId AS albumId,
			SUM(playCount) AS playCount,
			SUM(duration * playCount) AS listeningTimeMs
		FROM SongEntity
		WHERE playCount > 0 AND belongsToAlbumId IS NOT NULL
		GROUP BY belongsToAlbumId
		ORDER BY listeningTimeMs DESC
		LIMIT :limit
	""")
	fun getTopAlbumAggregates(limit: Int): Flow<List<AlbumPlayStatsRow>>

	@Query("""
		SELECT
			artistId AS artistId,
			SUM(playCount) AS playCount,
			SUM(duration * playCount) AS listeningTimeMs
		FROM SongEntity
		WHERE playCount > 0
		GROUP BY artistId
		ORDER BY listeningTimeMs DESC
		LIMIT :limit
	""")
	fun getTopArtistAggregates(limit: Int): Flow<List<ArtistPlayStatsRow>>

	@Query("SELECT belongsToAlbumId FROM SongEntity WHERE playCount > 0 GROUP BY belongsToAlbumId ORDER BY SUM(duration * playCount) DESC LIMIT :limit")
	fun getTopAlbumIds(limit: Int): Flow<List<String>>

	@Query("SELECT artistId FROM SongEntity WHERE playCount > 0 GROUP BY artistId ORDER BY SUM(duration * playCount) DESC LIMIT :limit")
	fun getTopArtistIds(limit: Int): Flow<List<String>>

	@Query("SELECT SUM(playCount) FROM SongEntity WHERE artistId = :artistId")
	fun getArtistPlayCount(artistId: String): Flow<Int?>

	@Query("SELECT SUM(duration * playCount) FROM SongEntity WHERE artistId = :artistId")
	fun getArtistListeningTime(artistId: String): Flow<Long?>

	@Query("SELECT SUM(duration * playCount) FROM SongEntity WHERE belongsToAlbumId = :albumId")
	fun getAlbumListeningTime(albumId: String): Flow<Long?>

	@Query("SELECT * FROM SongEntity WHERE belongsToAlbumId = :albumId")
	suspend fun getSongsByAlbumId(albumId: String): List<SongEntity>

	@Query("""
		SELECT * FROM SongEntity
		WHERE artistId = :artistId
		ORDER BY belongsToAlbumId, discNumber, trackNumber, title COLLATE NOCASE
	""")
	suspend fun getSongsByArtistId(artistId: String): List<SongEntity>

	@Query("""
		SELECT * FROM SongEntity 
		WHERE (artistId = :artistId OR (artistName IS NOT NULL AND LOWER(artistName) = LOWER(:artistName)) OR artists LIKE '%' || :artistId || '%' OR artists LIKE '%' || :artistName || '%')
		AND (belongsToAlbumId IS NULL OR belongsToAlbumId NOT IN (:excludedAlbumIds))
		ORDER BY playCount DESC, LOWER(title) ASC
	""")
	suspend fun getAppearsOnSongsForArtistInternal(
		artistId: String,
		artistName: String,
		excludedAlbumIds: List<String>
	): List<SongEntity>

	@Query("""
		SELECT * FROM SongEntity 
		WHERE (artistId = :artistId OR (artistName IS NOT NULL AND LOWER(artistName) = LOWER(:artistName)) OR artists LIKE '%' || :artistId || '%' OR artists LIKE '%' || :artistName || '%')
		ORDER BY playCount DESC, LOWER(title) ASC
	""")
	suspend fun getAppearsOnSongsForArtistAll(
		artistId: String,
		artistName: String
	): List<SongEntity>

	@Transaction
	suspend fun getAppearsOnSongsForArtist(
		artistId: String,
		artistName: String,
		excludedAlbumIds: List<String>
	): List<SongEntity> {
		return if (excludedAlbumIds.isEmpty()) {
			getAppearsOnSongsForArtistAll(artistId, artistName)
		} else {
			getAppearsOnSongsForArtistInternal(artistId, artistName, excludedAlbumIds)
		}
	}

	@Query("DELETE FROM SongEntity WHERE songId = :songId")
	suspend fun deleteSong(songId: String)

	// TODO
	@Query("SELECT EXISTS(SELECT 1 FROM SongEntity WHERE songId = :songId AND starredAt IS NOT NULL)")
	suspend fun isSongStarred(songId: String): Boolean

	@Query("SELECT userRating FROM SongEntity WHERE songId = :songId")
	suspend fun getSongRating(songId: String): Int?

	@Query("UPDATE SongEntity SET starredAt = :starredAt WHERE songId = :songId")
	suspend fun updateSongStarredAt(songId: String, starredAt: Instant?)

	@Query("UPDATE SongEntity SET userRating = :userRating WHERE songId = :songId")
	suspend fun updateSongRating(songId: String, userRating: Int?)

	@Query("DELETE FROM SongEntity")
	suspend fun clearAllSongs()

	@Query("SELECT songId FROM SongEntity")
	suspend fun getAllSongIds(): List<String>

	@Query("SELECT * FROM SongEntity WHERE songId IN (:ids)")
	suspend fun getSongsByIds(ids: List<String>): List<SongEntity>

	@Query("SELECT * FROM SongEntity ORDER BY RANDOM() LIMIT :count")
	suspend fun getRandomSongsList(count: Int): List<SongEntity>

	@Query("SELECT * FROM SongEntity WHERE title LIKE '%' || :query || '%' COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun searchSongsPage(query: String, limit: Int, offset: Int): List<SongEntity>

	@Query("SELECT songId, title, artistName, albumTitle, belongsToAlbumId AS albumId, coverArtId, duration, filePath, artists, albumArtists FROM SongEntity WHERE title LIKE '%' || :query || '%' COLLATE NOCASE LIMIT :limit OFFSET :offset")
	suspend fun searchPlayableSongsPage(query: String, limit: Int, offset: Int): List<PlayableSongRow>

	@Query("SELECT * FROM SongEntity WHERE title LIKE '%' || :query || '%' COLLATE NOCASE LIMIT :limit")
	suspend fun searchSongsList(query: String, limit: Int = 50): List<SongEntity>

	@Query("SELECT COUNT(*) FROM SongEntity WHERE title LIKE '%' || :query || '%' COLLATE NOCASE")
	suspend fun searchSongCount(query: String): Int

	@Query("""
		SELECT * FROM SongEntity
		WHERE belongsToAlbumId = :albumId
		ORDER BY discNumber, trackNumber, title COLLATE NOCASE
		LIMIT :limit OFFSET :offset
	""")
	suspend fun getAlbumSongs(albumId: String, limit: Int, offset: Int): List<SongEntity>

	@Query("""
		SELECT songId, title, artistName, albumTitle, belongsToAlbumId AS albumId, coverArtId, duration, filePath, artists, albumArtists FROM SongEntity
		WHERE belongsToAlbumId = :albumId
		ORDER BY discNumber, trackNumber, title COLLATE NOCASE
		LIMIT :limit OFFSET :offset
	""")
	suspend fun getAlbumPlayableSongs(albumId: String, limit: Int, offset: Int): List<PlayableSongRow>

	@Query("""
		SELECT songId, title, artistName, albumTitle, belongsToAlbumId AS albumId, coverArtId, duration, filePath, artists, albumArtists
		FROM SongEntity
		WHERE artistId = :artistId
		ORDER BY belongsToAlbumId, discNumber, trackNumber, title COLLATE NOCASE
	""")
	suspend fun getArtistPlayableSongs(artistId: String): List<PlayableSongRow>

	@Query("DELETE FROM SongEntity WHERE songId IN (:songIds)")
	suspend fun deleteSongsByIds(songIds: List<String>)

	@Transaction
	suspend fun updateSongsByAlbumId(albumId: String, remoteSongs: List<SongEntity>) {
		val remoteIds = remoteSongs.mapTo(HashSet()) { it.songId }
		val obsolete = getSongsByAlbumId(albumId)
			.mapNotNull { localSong -> localSong.songId.takeIf { it !in remoteIds } }
		if (obsolete.isNotEmpty()) {
			Logger.w("SongDao", "deleting ${obsolete.size} obsolete songs from album $albumId")
			obsolete.chunked(500).forEach { deleteSongsByIds(it) }
		}
		insertSongs(remoteSongs)
	}

	@Transaction
	suspend fun deleteObsoleteSongs(remoteIds: Set<String>) {
		val obsolete = getAllSongIds().filter { it !in remoteIds }
		if (obsolete.isEmpty()) return
		Logger.w("SongDao", "deleting ${obsolete.size} obsolete songs")
		obsolete.chunked(500).forEach { deleteSongsByIds(it) }
	}
}
