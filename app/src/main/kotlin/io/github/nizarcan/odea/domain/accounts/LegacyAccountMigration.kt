/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

import kotlinx.serialization.json.Json
import io.github.nizarcan.odea.domain.server.AuthMethod
import java.util.UUID

/**
 * Turns the old single account keys into account #1 the first time a build with accounts starts.
 * The migration only rewrites settings: the database, downloads, covers and player state are moved
 * by [AndroidAccountMigration] using the account id returned here, so the user keeps their library
 * and does not need to log in or sync again.
 */
class LegacyAccountMigration(
	private val store: AccountKeyValueStore,
	private val idFactory: () -> String = { UUID.randomUUID().toString() },
	private val now: () -> Long = { System.currentTimeMillis() },
	private val json: Json = Json {
		ignoreUnknownKeys = true
		encodeDefaults = true
	}
) {
	data class Outcome(val account: Account)

	companion object {
		val CREDENTIAL_KEYS = listOf(
			"instanceUrl",
			"username",
			"authMethod",
			"password",
			"apiKey",
			"jellyfinToken",
			"jellyfinUserId",
			"absAccessToken",
			"absRefreshToken",
			"absUserId"
		)

		fun hasLegacyCredentials(store: AccountKeyValueStore): Boolean =
			CREDENTIAL_KEYS.any { key ->
				key in store.keys() && store.string(key).isNotBlank()
			}
	}

	fun run(): Outcome? {
		// already migrated (or a fresh install that has accounts)
		if (store.string(AccountStore.ACCOUNTS_KEY).isNotBlank()) return null
		if (store.string(AccountStore.ACTIVE_ACCOUNT_KEY).isNotBlank()) return null
		if (!hasLegacyCredentials(store)) return null

		val authMethodName = store.string("authMethod")
			.takeIf { it.isNotBlank() }
			?.takeIf { runCatching { AuthMethod.valueOf(it) }.isSuccess }
			?: AuthMethod.Token.name

		val instanceUrl = store.string("instanceUrl")
		val username = store.string("username")

		val account = Account(
			id = idFactory(),
			authMethodName = authMethodName,
			instanceUrl = instanceUrl,
			username = username,
			label = defaultAccountLabel(instanceUrl),
			serverType = when (AuthMethod.valueOf(authMethodName)) {
				AuthMethod.Audiobookshelf -> "audiobookshelf"
				AuthMethod.Jellyfin -> "jellyfin"
				else -> null
			},
			addedAt = now()
		)

		val prefix = AccountFiles.accountKeyPrefix(account.id)

		// secrets are copied as the encrypted blobs they already are, so the same key decrypts them
		for (name in CREDENTIAL_KEYS) {
			val key = name
			if (key !in store.keys()) continue
			store.putString(prefix + name, store.string(key))
		}

		store.copyAccountPreferences(fromPrefix = "", toPrefix = prefix)

		for (name in CREDENTIAL_KEYS) store.remove(name)
		ACCOUNT_PREFERENCE_KEYS.forEach { (name, _) -> store.remove(name) }

		store.putString(AccountStore.ACCOUNTS_KEY, json.encodeToString(listOf(account)))
		store.putString(AccountStore.ACTIVE_ACCOUNT_KEY, account.id)
		store.putString(AccountStore.LEGACY_PLAYER_STATE_OWNER_KEY, account.id)

		return Outcome(account)
	}
}
