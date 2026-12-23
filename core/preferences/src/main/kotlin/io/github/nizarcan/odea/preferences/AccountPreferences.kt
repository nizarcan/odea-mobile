/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.preferences

import io.github.nizarcan.odea.domain.model.SyncedPlaylist
import io.github.nizarcan.odea.preferences.base.BasePreferenceManager
import com.russhwolf.settings.Settings as KmpSettings

/**
 * Preferences that belong to one server connection. The prefix is the account's key prefix
 * (`account.<id>.`), so the storage keys stay identical to the ones the app used before accounts
 * were scoped.
 */
public class AccountPreferences(
	settings: KmpSettings,
	accountKeyPrefix: String
) : BasePreferenceManager(settings) {
	private val prefix = accountKeyPrefix

	private fun accountKey(name: String): String = "$prefix$name"

	var customHeaders by preference(key = accountKey("customHeaders"), "")
	var lastFullSyncTime by preference(key = accountKey("lastFullSyncTime"), 0L)
	var syncedPlaylists by jsonPreference<Map<String, SyncedPlaylist>>(
		key = accountKey("syncedPlaylists"),
		defaultValue = emptyMap()
	)
	var proxyUrl by preference(key = accountKey("proxyUrl"), "")
	var dangerousSslNoopEnabled by preference(key = accountKey("dangerousSslNoopEnabled"), false)
	var ownPlaylistsOnly by preference(key = accountKey("ownPlaylistsOnly"), true)
	var alternateServerAddresses by jsonPreference<List<String>>(
		key = accountKey("alternateServerAddresses"),
		defaultValue = emptyList()
	)

	@Volatile
	private var cachedHeadersRaw: String? = null
	@Volatile
	private var cachedHeadersMap: Map<String, String> = emptyMap()

	fun customHeadersMap(): Map<String, String> {
		val raw = customHeaders
		if (raw == cachedHeadersRaw) return cachedHeadersMap
		val parsed = if (raw.isBlank()) {
			emptyMap()
		} else {
			buildMap {
				for (line in raw.lines()) {
					val parts = line.split(":", limit = 2)
					if (parts.size < 2) continue

					val key = parts[0].trim()
					val value = parts[1].trim()
					if (key.isNotEmpty() && value.isNotEmpty()) put(key, value)
				}
			}
		}
		cachedHeadersMap = parsed
		cachedHeadersRaw = raw
		return parsed
	}
}
