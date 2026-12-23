/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

enum class AccountPreferenceType {
	String,
	Boolean,
	Long
}

/**
 * Preferences that belong to one server connection and therefore move with the account. Everything
 * else in [io.github.nizarcan.odea.preferences.PreferenceManager] stays global (theme, fonts, player styles…).
 */
val ACCOUNT_PREFERENCE_KEYS: List<Pair<String, AccountPreferenceType>> = listOf(
	"customHeaders" to AccountPreferenceType.String,
	"proxyUrl" to AccountPreferenceType.String,
	"alternateServerAddresses" to AccountPreferenceType.String,
	"dangerousSslNoopEnabled" to AccountPreferenceType.Boolean,
	"lastFullSyncTime" to AccountPreferenceType.Long
)

fun AccountKeyValueStore.copyAccountPreferences(fromPrefix: String, toPrefix: String) {
	for ((name, type) in ACCOUNT_PREFERENCE_KEYS) {
		val from = "$fromPrefix$name"
		val to = "$toPrefix$name"
		if (from !in keys()) continue

		when (type) {
			AccountPreferenceType.String -> putString(to, string(from))
			AccountPreferenceType.Boolean -> putBoolean(to, boolean(from))
			AccountPreferenceType.Long -> putLong(to, long(from))
		}
	}
}
