/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.playback

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import io.github.nizarcan.odea.domain.model.settings.EqualizerConfig
import io.github.nizarcan.odea.util.Logger

class EqualizerManager(
	private val preferences: DataStore<Preferences>
) {
	private val json = Json
	private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

	val config: StateFlow<EqualizerConfig> = preferences.data
		.map { it[KEY_CONFIG] }
		.distinctUntilChanged()
		.map { raw ->
			if (raw == null) return@map EqualizerConfig()
			try {
				json.decodeFromString<EqualizerConfig>(raw)
			} catch (ex: SerializationException) {
				Logger.e("EqualizerManager", "failed to deserialise config", ex)
				EqualizerConfig()
			} catch (ex: Exception) {
				Logger.e("EqualizerManager", "failed to read config", ex)
				EqualizerConfig()
			}
		}
		.stateIn(
			scope = scope,
			started = SharingStarted.Eagerly,
			initialValue = EqualizerConfig()
		)

	suspend fun setConfig(value: EqualizerConfig) {
		try {
			preferences.edit { it[KEY_CONFIG] = json.encodeToString(value) }
		} catch (ex: SerializationException) {
			Logger.e("EqualizerManager", "failed to serialise config", ex)
		} catch (ex: Exception) {
			Logger.e("EqualizerManager", "failed to save config", ex)
		}
	}

	private inline fun <T> preferenceStateFlow(crossinline transform: (Preferences) -> T): StateFlow<T> {
		return preferences.data
			.map(transform)
			.stateIn(
				scope = scope,
				started = SharingStarted.Eagerly,
				initialValue = transform(emptyPreferences())
			)
	}

	private companion object {
		val KEY_CONFIG = stringPreferencesKey("equalizer_config")
	}
}
