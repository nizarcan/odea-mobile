/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow
import io.github.nizarcan.odea.database.entity.ArtistEntity
import io.github.nizarcan.odea.database.entity.BookMetadataEntity
import io.github.nizarcan.odea.database.entity.BookProgressEntity
import io.github.nizarcan.odea.database.entity.BookSeriesCrossRef
import io.github.nizarcan.odea.database.entity.SeriesEntity
import io.github.nizarcan.odea.domain.model.DomainChapter
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * One album with its audiobook metadata and progress, plus the downloaded song counts used for the
 * downloaded badge. Series links are loaded separately so a book in several series still yields a
 * single row.
 */
data class BookRow(
	val albumId: String,
	val name: String?,
	val artistName: String?,
	val artistId: String,
	val duration: Duration?,
	val coverArtId: String?,
	val year: Int?,
	val genres: List<String>,
	val chapters: List<DomainChapter>?,
	val addedAt: Instant,
	val metadataSubtitle: String?,
	val metadataNarrators: List<String>?,
	val metadataDescription: String?,
	val metadataPublisher: String?,
	val metadataLanguage: String?,
	val metadataIsbn: String?,
	val metadataAsin: String?,
	val metadataExplicit: Boolean?,
	val metadataAddedAt: Instant?,
	val progressCurrentTime: Duration?,
	val progressDuration: Duration?,
	val progressProgress: Float?,
	val progressIsFinished: Boolean?,
	val progressLastUpdate: Instant?,
	val progressFinishedAt: Instant?,
	val downloadedSongs: Int,
	val downloadedBytes: Long,
	val totalSongs: Int
)

/** A book-to-series link joined with the series name. */
data class BookSeriesRow(
	val albumId: String,
	val seriesId: String,
	val seriesName: String,
	val sequence: String?
)

@Dao
interface AudiobookDao {
	@Insert(onConflict = OnConflictStrategy.REPLACE)
	suspend fun upsertBookMetadata(metadata: BookMetadataEntity)

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	suspend fun upsertBookMetadata(metadata: List<BookMetadataEntity>)

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	suspend fun upsertSeries(series: List<SeriesEntity>)

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	suspend fun upsertBookSeries(refs: List<BookSeriesCrossRef>)

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	suspend fun upsertProgress(progress: BookProgressEntity)

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	suspend fun upsertProgress(progress: List<BookProgressEntity>)

	@Query("SELECT seriesId FROM SeriesEntity")
	suspend fun getAllSeriesIds(): List<String>

	@Query("DELETE FROM SeriesEntity WHERE seriesId IN (:seriesIds)")
	suspend fun deleteSeriesByIds(seriesIds: List<String>)

	@Query("DELETE FROM BookSeriesCrossRef WHERE seriesId IN (:seriesIds)")
	suspend fun deleteBookSeriesBySeriesIds(seriesIds: List<String>)

	@Query("SELECT DISTINCT seriesId FROM BookSeriesCrossRef")
	suspend fun getAllBookSeriesIds(): List<String>

	@Transaction
	suspend fun deleteSeriesNotIn(seriesIds: List<String>) {
		val keep = seriesIds.toHashSet()
		val obsolete = getAllSeriesIds().filter { it !in keep }
		obsolete.chunked(SQL_CHUNK_SIZE).forEach { deleteSeriesByIds(it) }
	}

	@Transaction
	suspend fun deleteBookSeriesNotIn(seriesIds: List<String>) {
		val keep = seriesIds.toHashSet()
		val obsolete = getAllBookSeriesIds().filter { it !in keep }
		obsolete.chunked(SQL_CHUNK_SIZE).forEach { deleteBookSeriesBySeriesIds(it) }
	}

	@Query("DELETE FROM BookSeriesCrossRef WHERE albumId = :albumId")
	suspend fun deleteBookSeriesForAlbum(albumId: String)

	@Query("DELETE FROM BookSeriesCrossRef WHERE albumId IN (:albumIds)")
	suspend fun deleteBookSeriesForAlbums(albumIds: List<String>)

	@Query("SELECT albumId FROM BookProgressEntity")
	suspend fun getAllProgressAlbumIds(): List<String>

	@Query("DELETE FROM BookProgressEntity WHERE albumId IN (:albumIds)")
	suspend fun deleteProgressByAlbumIds(albumIds: List<String>)

	@Transaction
	suspend fun deleteProgressNotIn(albumIds: List<String>) {
		val keep = albumIds.toHashSet()
		val obsolete = getAllProgressAlbumIds().filter { it !in keep }
		obsolete.chunked(SQL_CHUNK_SIZE).forEach { deleteProgressByAlbumIds(it) }
	}

	@Query("DELETE FROM BookProgressEntity")
	suspend fun clearProgress()

	@Query(BOOK_QUERY + " ORDER BY LOWER(a.name) COLLATE NOCASE ASC")
	fun getBooks(): Flow<List<BookRow>>

	@Query(BOOK_QUERY + " ORDER BY LOWER(a.name) COLLATE NOCASE ASC")
	suspend fun getBooksOnce(): List<BookRow>

	@Query(BOOK_QUERY + " AND a.albumId = :albumId LIMIT 1")
	suspend fun getBook(albumId: String): BookRow?

	@Query(BOOK_QUERY + " AND a.albumId = :albumId LIMIT 1")
	fun observeBook(albumId: String): Flow<BookRow?>

	@Query(BOOK_QUERY + " AND a.albumId IN (:albumIds)")
	suspend fun getBooksByIds(albumIds: List<String>): List<BookRow>

	@Query(
		"""
		SELECT c.albumId AS albumId, c.seriesId AS seriesId, s.name AS seriesName, c.sequence AS sequence
		FROM BookSeriesCrossRef c
		JOIN SeriesEntity s ON s.seriesId = c.seriesId
		ORDER BY c.albumId, LOWER(s.name) COLLATE NOCASE
		"""
	)
	fun getAllBookSeries(): Flow<List<BookSeriesRow>>

	@Query(
		"""
		SELECT c.albumId AS albumId, c.seriesId AS seriesId, s.name AS seriesName, c.sequence AS sequence
		FROM BookSeriesCrossRef c
		JOIN SeriesEntity s ON s.seriesId = c.seriesId
		WHERE c.albumId = :albumId
		ORDER BY LOWER(s.name) COLLATE NOCASE
		"""
	)
	suspend fun getBookSeries(albumId: String): List<BookSeriesRow>

	@Query(
		"""
		SELECT c.albumId AS albumId, c.seriesId AS seriesId, s.name AS seriesName, c.sequence AS sequence
		FROM BookSeriesCrossRef c
		JOIN SeriesEntity s ON s.seriesId = c.seriesId
		WHERE c.albumId = :albumId
		ORDER BY LOWER(s.name) COLLATE NOCASE
		"""
	)
	fun observeBookSeries(albumId: String): Flow<List<BookSeriesRow>>

	@Query(
		"""
		SELECT c.albumId AS albumId, c.seriesId AS seriesId, s.name AS seriesName, c.sequence AS sequence
		FROM BookSeriesCrossRef c
		JOIN SeriesEntity s ON s.seriesId = c.seriesId
		WHERE c.albumId IN (:albumIds)
		ORDER BY c.albumId, LOWER(s.name) COLLATE NOCASE
		"""
	)
	suspend fun getBookSeriesByAlbumIds(albumIds: List<String>): List<BookSeriesRow>

	@Query("SELECT * FROM SeriesEntity ORDER BY LOWER(name) COLLATE NOCASE ASC")
	fun getSeries(): Flow<List<SeriesEntity>>

	@Query("SELECT * FROM SeriesEntity WHERE seriesId = :seriesId LIMIT 1")
	suspend fun getSeriesById(seriesId: String): SeriesEntity?

	@Query("SELECT * FROM ArtistEntity ORDER BY LOWER(name) COLLATE NOCASE ASC")
	fun getAuthors(): Flow<List<ArtistEntity>>

	@Query("SELECT * FROM ArtistEntity WHERE artistId = :artistId LIMIT 1")
	suspend fun getAuthor(artistId: String): ArtistEntity?

	@Query("SELECT * FROM BookProgressEntity WHERE albumId = :albumId LIMIT 1")
	suspend fun getProgress(albumId: String): BookProgressEntity?

	@Query("SELECT * FROM BookProgressEntity WHERE isFinished = 0 ORDER BY lastUpdate DESC")
	fun getUnfinishedProgress(): Flow<List<BookProgressEntity>>

	@Query("SELECT * FROM BookProgressEntity")
	suspend fun getAllProgress(): List<BookProgressEntity>

	@Query("SELECT * FROM BookProgressEntity")
	fun observeAllProgress(): Flow<List<BookProgressEntity>>

	@Query("SELECT * FROM BookProgressEntity WHERE albumId IN (:albumIds)")
	suspend fun getProgressByAlbumIds(albumIds: List<String>): List<BookProgressEntity>

	@Query("SELECT artistId FROM ArtistEntity")
	suspend fun getAllAuthorIds(): List<String>

	companion object {
		private const val SQL_CHUNK_SIZE = 500

		const val BOOK_QUERY = """
			SELECT
				a.albumId AS albumId,
				a.name AS name,
				a.artistName AS artistName,
				a.artistId AS artistId,
				a.duration AS duration,
				a.coverArtId AS coverArtId,
				a.year AS year,
				a.genres AS genres,
				a.chapters AS chapters,
				a.createdAt AS addedAt,
				m.subtitle AS metadataSubtitle,
				m.narrators AS metadataNarrators,
				m.description AS metadataDescription,
				m.publisher AS metadataPublisher,
				m.language AS metadataLanguage,
				m.isbn AS metadataIsbn,
				m.asin AS metadataAsin,
				m.explicit AS metadataExplicit,
				m.addedAt AS metadataAddedAt,
				p.currentTime AS progressCurrentTime,
				p.duration AS progressDuration,
				p.progress AS progressProgress,
				p.isFinished AS progressIsFinished,
				p.lastUpdate AS progressLastUpdate,
				p.finishedAt AS progressFinishedAt,
				COALESCE(dl.downloadedSongs, 0) AS downloadedSongs,
				COALESCE(dl.downloadedBytes, 0) AS downloadedBytes,
				COALESCE(dl.totalSongs, 0) AS totalSongs
			FROM AlbumEntity a
			LEFT JOIN BookMetadataEntity m ON m.albumId = a.albumId
			LEFT JOIN BookProgressEntity p ON p.albumId = a.albumId
			LEFT JOIN (
				SELECT
					sg.belongsToAlbumId AS albumId,
					COUNT(*) AS totalSongs,
					SUM(CASE WHEN d.status = 'DOWNLOADED' THEN 1 ELSE 0 END) AS downloadedSongs,
					COALESCE(SUM(CASE WHEN d.status = 'DOWNLOADED' THEN d.fileSize ELSE 0 END), 0) AS downloadedBytes
				FROM SongEntity sg
				LEFT JOIN DownloadEntity d ON d.songId = sg.songId
				GROUP BY sg.belongsToAlbumId
			) dl ON dl.albumId = a.albumId
			WHERE 1 = 1
		"""
	}
}
