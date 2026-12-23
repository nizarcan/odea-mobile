/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cheap library size for the account switcher: one count per account database.
 *
 * Inactive databases are only read from here. The active one is queried through Room by the
 * caller, because opening the same file through the framework SQLite and Room's bundled driver at
 * the same time is not safe. Accounts whose scope is still alive (e.g. the old tree fading out
 * after a switch) are skipped for the same reason.
 */
object AccountLibraryInfo {
	suspend fun load(
		context: Context,
		accounts: List<Account>,
		activeAccountId: String?,
		liveAccountIds: Set<String> = emptySet(),
		activeAccountCount: suspend () -> Int?
	): Map<String, Int?> = withContext(Dispatchers.IO) {
		accounts.associate { account ->
			account.id to when {
				account.id == activeAccountId -> activeAccountCount()
				account.id in liveAccountIds -> null
				else -> count(context, account.id)
			}
		}
	}

	private fun count(context: Context, accountId: String): Int? {
		val file = context.getDatabasePath(AccountFiles.databaseName(accountId))
		if (!file.isFile) return null

		return runCatching {
			SQLiteDatabase.openDatabase(
				file.absolutePath,
				null,
				SQLiteDatabase.OPEN_READONLY
			).use { database ->
				database.rawQuery("SELECT COUNT(*) FROM AlbumEntity", null).use { cursor ->
					if (cursor.moveToFirst()) cursor.getInt(0) else 0
				}
			}
		}.getOrNull()
	}
}
