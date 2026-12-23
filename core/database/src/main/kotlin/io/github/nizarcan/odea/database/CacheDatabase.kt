/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database

import androidx.room3.AutoMigration
import androidx.room3.ColumnTypeConverters
import androidx.room3.DaoReturnTypeConverters
import androidx.room3.Database
import androidx.room3.RewriteQueriesToDropUnusedColumns
import androidx.room3.RoomDatabase
import androidx.room3.paging.PagingSourceDaoReturnTypeConverter
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.database.dao.AudiobookDao
import io.github.nizarcan.odea.database.dao.ArtistDao
import io.github.nizarcan.odea.database.dao.DownloadDao
import io.github.nizarcan.odea.database.dao.GenreDao
import io.github.nizarcan.odea.database.dao.LyricDao
import io.github.nizarcan.odea.database.dao.PlaylistDao
import io.github.nizarcan.odea.database.dao.RadioDao
import io.github.nizarcan.odea.database.dao.SongDao
import io.github.nizarcan.odea.database.dao.SyncActionDao
import io.github.nizarcan.odea.database.entity.AlbumEntity
import io.github.nizarcan.odea.database.entity.ArtistEntity
import io.github.nizarcan.odea.database.entity.BookMetadataEntity
import io.github.nizarcan.odea.database.entity.BookProgressEntity
import io.github.nizarcan.odea.database.entity.BookSeriesCrossRef
import io.github.nizarcan.odea.database.entity.SeriesEntity
import io.github.nizarcan.odea.database.entity.DownloadEntity
import io.github.nizarcan.odea.database.entity.GenreEntity
import io.github.nizarcan.odea.database.entity.LyricEntity
import io.github.nizarcan.odea.database.entity.PlaylistEntity
import io.github.nizarcan.odea.database.entity.PlaylistSongCrossRef
import io.github.nizarcan.odea.database.entity.RadioEntity
import io.github.nizarcan.odea.database.entity.SongEntity
import io.github.nizarcan.odea.database.entity.SyncActionEntity

@Database(
	version = 31,
	entities = [
		AlbumEntity::class,
		ArtistEntity::class,
		DownloadEntity::class,
		GenreEntity::class,
		LyricEntity::class,
		PlaylistEntity::class,
		PlaylistSongCrossRef::class,
		RadioEntity::class,
		SongEntity::class,
		SyncActionEntity::class,
		BookMetadataEntity::class,
		SeriesEntity::class,
		BookSeriesCrossRef::class,
		BookProgressEntity::class
	],
	autoMigrations = [
		AutoMigration(from = 24, to = 25),
		AutoMigration(from = 25, to = 26),
		AutoMigration(from = 26, to = 27),
		AutoMigration(from = 27, to = 28),
		AutoMigration(from = 28, to = 29),
		AutoMigration(from = 29, to = 30),
		AutoMigration(from = 30, to = 31)
	]
)
@ColumnTypeConverters(Converters::class)
@DaoReturnTypeConverters(PagingSourceDaoReturnTypeConverter::class)
@RewriteQueriesToDropUnusedColumns
abstract class CacheDatabase : RoomDatabase() {
	abstract fun albumDao(): AlbumDao
	abstract fun audiobookDao(): AudiobookDao
	abstract fun artistDao(): ArtistDao
	abstract fun downloadDao(): DownloadDao
	abstract fun genreDao(): GenreDao
	abstract fun lyricDao(): LyricDao
	abstract fun playlistDao(): PlaylistDao
	abstract fun radioDao(): RadioDao
	abstract fun songDao(): SongDao
	abstract fun syncActionDao(): SyncActionDao
}
