/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.di

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import org.koin.android.ext.koin.androidApplication
import org.koin.dsl.onClose
import org.koin.dsl.module
import io.github.nizarcan.odea.database.CacheDatabase
import io.github.nizarcan.odea.domain.accounts.AccountFiles
import io.github.nizarcan.odea.domain.accounts.AccountSession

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
