/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.widgets.nowplaying

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

object NowPlayingKeys {
	val isPlaying = booleanPreferencesKey("is_playing")
	val titleKey = stringPreferencesKey("title")
	val artistKey = stringPreferencesKey("artist")
	val artUrlKey = stringPreferencesKey("art_url")
}
