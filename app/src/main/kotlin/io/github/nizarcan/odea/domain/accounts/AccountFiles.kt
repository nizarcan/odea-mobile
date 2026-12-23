/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

/**
 * Names for everything that belongs to one account: credentials and connection preferences in the
 * settings store, the Room database, player state, downloads and the local cover cache.
 */
object AccountFiles {
	const val LEGACY_DATABASE_NAME = "cache.db"
	const val LEGACY_DOWNLOADS_DIR = "downloads"
	const val LEGACY_COVERS_DIR = "covers"
	const val LEGACY_PLAYER_STATE_KEY = "player_state"
	const val DATABASE_PREFIX = "cache-"
	const val ACCOUNT_KEY_PREFIX = "account."
	const val PENDING_KEY_PREFIX = "account.pending."

	fun databaseName(accountId: String?): String =
		if (accountId.isNullOrBlank()) "${DATABASE_PREFIX}none.db" else "$DATABASE_PREFIX$accountId.db"

	fun downloadsDirName(accountId: String): String = "$LEGACY_DOWNLOADS_DIR/$accountId"

	fun coversDirName(accountId: String): String = "$LEGACY_COVERS_DIR/$accountId"

	fun playerStateKey(accountId: String): String = "$LEGACY_PLAYER_STATE_KEY.$accountId"

	fun accountKey(accountId: String, name: String): String = "$ACCOUNT_KEY_PREFIX$accountId.$name"

	fun accountKeyPrefix(accountId: String?): String = accountId
		?.takeIf { it.isNotBlank() }
		?.let { "$ACCOUNT_KEY_PREFIX$it." }
		?: PENDING_KEY_PREFIX
}
