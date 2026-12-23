/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import io.github.nizarcan.odea.domain.accounts.AccountFiles
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.ui.core.PlayerUiState
import io.github.nizarcan.odea.util.Logger

class PlayerStateRepository(
	private val preferences: DataStore<Preferences>,
	private val accountStore: AccountStore,
	accountSession: AccountSession
) {
	private val fixedAccountId = accountSession.accountId
	private val json = Json {
		ignoreUnknownKeys = true
	}

	private fun stateKey(accountId: String) = stringPreferencesKey(
		AccountFiles.playerStateKey(accountId)
	)

	suspend fun getState(): PlayerUiState = withContext(Dispatchers.IO) {
		val accountId = fixedAccountId ?: return@withContext PlayerUiState()
		val key = stateKey(accountId)

		val prefs = preferences.data.first()
		val stored = prefs[key]
		val encoded = stored ?: legacyStateFor(accountId, prefs)

		if (encoded.isNullOrBlank()) return@withContext PlayerUiState()

		if (stored == null) {
			// the old single queue becomes account #1's queue, once
			runCatching {
				preferences.edit {
					it[key] = encoded
					it.remove(LEGACY_STATE)
				}
			}
			accountStore.clearLegacyPlayerStateOwner()
		}

		try {
			json.decodeFromString<PlayerUiState>(encoded)
		} catch (ex: SerializationException) {
			Logger.e("PlayerStateRepository", "failed to deserialise state", ex)
			PlayerUiState()
		} catch (ex: Exception) {
			Logger.e("PlayerStateRepository", "failed to read state", ex)
			PlayerUiState()
		}
	}

	private fun legacyStateFor(accountId: String, prefs: Preferences): String? =
		if (accountStore.legacyPlayerStateOwner() == accountId) prefs[LEGACY_STATE] else null

	suspend fun setState(value: PlayerUiState) = withContext(Dispatchers.IO) {
		val accountId = fixedAccountId ?: return@withContext
		try {
			// Omit currentCollection (which embeds all songs of an album/playlist) and transient
			// stream metrics from DataStore persistence to keep serialization fast and compact.
			val compact = value.copy(
				currentCollection = null,
				isLoading = false,
				playbackBitrate = null,
				playbackBitDepth = null,
				playbackSampleRate = null,
				playbackMimeType = null
			)
			val encoded = json.encodeToString(compact)
			preferences.edit { it[stateKey(accountId)] = encoded }
		} catch (ex: SerializationException) {
			Logger.e("PlayerStateRepository", "failed to serialise state", ex)
		} catch (ex: Exception) {
			Logger.e("PlayerStateRepository", "failed to save state", ex)
		}
	}

	/** Drops the saved queue and playback state of a removed account. */
	suspend fun clear(accountId: String) {
		runCatching {
			preferences.edit { it.remove(stateKey(accountId)) }
		}
	}

	private companion object {
		val LEGACY_STATE = stringPreferencesKey(AccountFiles.LEGACY_PLAYER_STATE_KEY)
	}
}
