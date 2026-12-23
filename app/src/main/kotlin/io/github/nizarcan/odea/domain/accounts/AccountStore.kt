/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Persists the account list and the active account. Credentials and connection preferences live
 * under per account keys built by [AccountFiles], so this class never sees secrets.
 */
class AccountStore(
	private val store: AccountKeyValueStore,
	private val json: Json = Json {
		ignoreUnknownKeys = true
		encodeDefaults = true
	}
) {
	companion object {
		const val ACCOUNTS_KEY = "accounts"
		const val ACTIVE_ACCOUNT_KEY = "activeAccountId"
		const val LEGACY_PLAYER_STATE_OWNER_KEY = "legacyPlayerStateAccountId"
	}

	@Volatile
	private var cachedRawAccounts: String? = null
	@Volatile
	private var cachedAccounts: List<Account> = emptyList()

	val accounts: List<Account>
		get() {
			val raw = store.string(ACCOUNTS_KEY)
			if (raw.isBlank()) {
				cachedRawAccounts = ""
				cachedAccounts = emptyList()
				return emptyList()
			}
			if (raw == cachedRawAccounts) return cachedAccounts
			val decoded = runCatching { json.decodeFromString<List<Account>>(raw) }.getOrDefault(emptyList())
			cachedAccounts = decoded
			cachedRawAccounts = raw
			return decoded
		}

	/** Stored active account, falling back to the first account if the stored id is stale. */
	val activeAccountId: String?
		get() {
			val list = accounts
			val stored = store.string(ACTIVE_ACCOUNT_KEY)
			if (stored.isNotBlank() && list.any { it.id == stored }) return stored
			return list.firstOrNull()?.id
		}

	val activeAccount: Account?
		get() {
			val list = accounts
			val stored = store.string(ACTIVE_ACCOUNT_KEY)
			if (stored.isNotBlank()) {
				list.firstOrNull { it.id == stored }?.let { return it }
			}
			return list.firstOrNull()
		}

	fun account(id: String): Account? = accounts.firstOrNull { it.id == id }

	fun setAccounts(accounts: List<Account>) {
		val encoded = json.encodeToString(accounts)
		cachedAccounts = accounts
		cachedRawAccounts = encoded
		store.putString(ACCOUNTS_KEY, encoded)
	}

	fun setActiveAccountId(accountId: String?) {
		store.putString(ACTIVE_ACCOUNT_KEY, accountId.orEmpty())
	}

	fun add(account: Account) {
		val updated = accounts.filterNot { it.id == account.id } + account
		setAccounts(updated)
	}

	fun update(account: Account) {
		val list = accounts
		if (list.none { it.id == account.id }) return
		setAccounts(list.map { if (it.id == account.id) account else it })
	}

	fun rename(accountId: String, label: String) {
		account(accountId)?.let { update(it.copy(label = label.trim())) }
	}

	/** Removes the account and returns the id of the account that should become active next. */
	fun remove(accountId: String): String? {
		val list = accounts
		val storedActive = store.string(ACTIVE_ACCOUNT_KEY)
		val currentActive = if (storedActive.isNotBlank() && list.any { it.id == storedActive }) {
			storedActive
		} else {
			list.firstOrNull()?.id
		}
		val wasActive = currentActive == accountId
		val remaining = list.filterNot { it.id == accountId }
		setAccounts(remaining)

		val next = nextActiveAccount(accountId, list)
		if (wasActive) setActiveAccountId(next?.id)
		return if (wasActive) next?.id else currentActive
	}

	fun nextActiveAccount(removingId: String, from: List<Account> = accounts): Account? =
		from.firstOrNull { it.id != removingId }

	fun findDuplicate(
		instanceUrl: String,
		username: String,
		excludingId: String? = null
	): Account? {
		val normalizedUrl = normalizeServerUrl(instanceUrl)
		val normalizedUser = username.trim().lowercase()
		return accounts.firstOrNull { account ->
			account.id != excludingId &&
				normalizeServerUrl(account.instanceUrl) == normalizedUrl &&
				account.username.trim().lowercase() == normalizedUser
		}
	}

	fun credentialKey(accountId: String?, name: String): String =
		AccountFiles.accountKey(accountId.orEmpty(), name)

	fun preferenceKeyPrefix(accountId: String?): String = AccountFiles.accountKeyPrefix(accountId)

	/** Copy connection options that were set before the first account existed under `account.pending.`. */
	fun adoptPendingPreferences(accountId: String) {
		store.copyAccountPreferences(
			fromPrefix = AccountFiles.PENDING_KEY_PREFIX,
			toPrefix = preferenceKeyPrefix(accountId)
		)
	}

	fun removeAccountKeys(accountId: String) {
		val prefix = preferenceKeyPrefix(accountId)
		store.keys()
			.filter { it.startsWith(prefix) }
			.forEach(store::remove)
	}

	fun legacyPlayerStateOwner(): String? =
		store.string(LEGACY_PLAYER_STATE_OWNER_KEY).takeIf { it.isNotBlank() }

	fun clearLegacyPlayerStateOwner() {
		store.remove(LEGACY_PLAYER_STATE_OWNER_KEY)
	}

	/**
	 * Namespaces cover cache keys so two servers cannot serve each other's artwork. The account id
	 * is passed in because scoped code must use its fixed session id, not the active one.
	 */
	fun coverCachePrefix(accountId: String?): String = "${accountId.orEmpty()}|"

	fun coverCacheKey(accountId: String?, coverArtId: String): String =
		coverCachePrefix(accountId) + coverArtId

	private fun avatarCachePrefix(accountId: String?): String = coverCachePrefix(accountId) + "avatar:"

	/**
	 * The URL of an avatar contains a new salt every time. The key changes once a day, because
	 * nothing tells when somebody picked another picture.
	 */
	fun avatarCacheKey(
		accountId: String?,
		username: String,
		now: Instant = Clock.System.now()
	): String = avatarCachePrefix(accountId) + username + "#day=" + now.epochSeconds.seconds.inWholeDays

	fun isAvatarCacheKey(accountId: String?, cacheKey: String?): Boolean =
		cacheKey?.startsWith(avatarCachePrefix(accountId)) == true

	fun coverCacheKey(accountId: String?, coverArtId: String?, coverVersion: String?): String =
		coverCacheKey(accountId, listOfNotNull(coverArtId, coverVersion).joinToString("_"))
}

/**
 * Scheme and host are case insensitive, the path is not. A missing scheme is treated as https, the
 * same way the login form normalises input.
 */
fun normalizeServerUrl(rawUrl: String): String {
	val trimmed = rawUrl.trim().removeSuffix("/")
	if (trimmed.isEmpty()) return ""

	val withScheme = if (
		trimmed.startsWith("http://", ignoreCase = true) ||
		trimmed.startsWith("https://", ignoreCase = true)
	) {
		trimmed
	} else {
		"https://$trimmed"
	}

	return runCatching {
		val uri = java.net.URI(withScheme)
		val scheme = uri.scheme?.lowercase() ?: "https"
		val host = uri.host?.lowercase() ?: return@runCatching withScheme.lowercase()
		val port = uri.port.takeIf { it > 0 && it != 80 && it != 443 }?.let { ":$it" }.orEmpty()
		val path = uri.path.orEmpty().removeSuffix("/")
		"$scheme://$host$port$path"
	}.getOrDefault(withScheme.lowercase())
}
