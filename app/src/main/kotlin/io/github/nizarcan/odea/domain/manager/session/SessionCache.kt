/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session

import kotlinx.serialization.json.Json
import io.github.nizarcan.odea.domain.model.DomainUser
import io.github.nizarcan.odea.domain.server.ServerInfo

/**
 * Last known user and server info for one account, stored under the account's key prefix so
 * [io.github.nizarcan.odea.domain.accounts.AccountStore.removeAccountKeys] removes it with the account.
 *
 * The cache is only a hint for the first frame after opening an account; the background restore
 * replaces it with fresh values.
 */
class SessionCache(
	private val readValue: (String) -> String,
	private val writeValue: (String, String) -> Unit,
	private val removeValue: (String) -> Unit
) {
	private companion object {
		const val USER_KEY = "currentUser"
		const val SERVER_INFO_KEY = "serverInfo"
	}

	private val json = Json {
		ignoreUnknownKeys = true
		encodeDefaults = true
	}

	fun readUser(): DomainUser? = decode(USER_KEY)

	fun readServerInfo(): ServerInfo? = decode(SERVER_INFO_KEY)

	fun write(user: DomainUser, serverInfo: ServerInfo?) {
		runCatching { writeValue(USER_KEY, json.encodeToString(user)) }
		runCatching {
			if (serverInfo != null) {
				writeValue(SERVER_INFO_KEY, json.encodeToString(serverInfo))
			} else {
				removeValue(SERVER_INFO_KEY)
			}
		}
	}

	fun clear() {
		runCatching { removeValue(USER_KEY) }
		runCatching { removeValue(SERVER_INFO_KEY) }
	}

	private inline fun <reified T> decode(name: String): T? = runCatching {
		val raw = readValue(name)
		if (raw.isBlank()) null else json.decodeFromString<T>(raw)
	}.getOrNull()
}

/**
 * A session with stored credentials is authenticated immediately, even before the background
 * restore validated them. Cached values may be null (first run or after a decode failure), which is
 * the same shape the offline path already uses.
 */
internal fun initialSessionState(
	hasStoredCredentials: Boolean,
	cachedUser: DomainUser?,
	cachedServerInfo: ServerInfo?
): SessionState = if (hasStoredCredentials) {
	SessionState.Authenticated(
		currentUser = cachedUser,
		serverInfo = cachedServerInfo
	)
} else {
	SessionState.Unauthenticated
}
