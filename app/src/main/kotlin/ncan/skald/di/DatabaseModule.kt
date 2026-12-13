/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.di

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import org.koin.android.ext.koin.androidApplication
import org.koin.dsl.onClose
import org.koin.dsl.module
import ncan.skald.database.CacheDatabase
import ncan.skald.domain.accounts.AccountFiles
import ncan.skald.domain.accounts.AccountSession

val databaseModule = module {
	scope<AccountSession> {
		scoped<CacheDatabase> {
			val context = androidApplication()
			val dbPath = context
				.getDatabasePath(AccountFiles.databaseName(get<AccountSession>().accountId))
				.absolutePath
			Room
				.databaseBuilder<CacheDatabase>(context, dbPath)
				.setDriver(BundledSQLiteDriver())
				.fallbackToDestructiveMigration(true)
				.build()
		} onClose { it?.close() }

		scoped { get<CacheDatabase>().albumDao() }
		scoped { get<CacheDatabase>().audiobookDao() }
		scoped { get<CacheDatabase>().artistDao() }
		scoped { get<CacheDatabase>().genreDao() }
		scoped { get<CacheDatabase>().lyricDao() }
		scoped { get<CacheDatabase>().playlistDao() }
		scoped { get<CacheDatabase>().radioDao() }
		scoped { get<CacheDatabase>().songDao() }
		scoped { get<CacheDatabase>().syncActionDao() }
		scoped { get<CacheDatabase>().downloadDao() }
	}
}
