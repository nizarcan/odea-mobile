/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.database

import androidx.room3.AutoMigration
import androidx.room3.ColumnTypeConverters
import androidx.room3.DaoReturnTypeConverters
import androidx.room3.Database
import androidx.room3.RewriteQueriesToDropUnusedColumns
import androidx.room3.RoomDatabase
import androidx.room3.paging.PagingSourceDaoReturnTypeConverter
import ncan.skald.database.dao.AlbumDao
import ncan.skald.database.dao.AudiobookDao
import ncan.skald.database.dao.ArtistDao
import ncan.skald.database.dao.DownloadDao
import ncan.skald.database.dao.GenreDao
import ncan.skald.database.dao.LyricDao
import ncan.skald.database.dao.PlaylistDao
import ncan.skald.database.dao.RadioDao
import ncan.skald.database.dao.SongDao
import ncan.skald.database.dao.SyncActionDao
import ncan.skald.database.entity.AlbumEntity
import ncan.skald.database.entity.ArtistEntity
import ncan.skald.database.entity.BookMetadataEntity
import ncan.skald.database.entity.BookProgressEntity
import ncan.skald.database.entity.BookSeriesCrossRef
import ncan.skald.database.entity.SeriesEntity
import ncan.skald.database.entity.DownloadEntity
import ncan.skald.database.entity.GenreEntity
import ncan.skald.database.entity.LyricEntity
import ncan.skald.database.entity.PlaylistEntity
import ncan.skald.database.entity.PlaylistSongCrossRef
import ncan.skald.database.entity.RadioEntity
import ncan.skald.database.entity.SongEntity
import ncan.skald.database.entity.SyncActionEntity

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
