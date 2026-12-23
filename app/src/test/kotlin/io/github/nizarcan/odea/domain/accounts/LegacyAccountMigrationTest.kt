/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LegacyAccountMigrationTest {
	private class FakeStore : AccountKeyValueStore {
		val strings = mutableMapOf<String, String>()
		val longs = mutableMapOf<String, Long>()
		val booleans = mutableMapOf<String, Boolean>()

		override fun string(key: String, defaultValue: String): String =
			strings[key] ?: defaultValue

		override fun putString(key: String, value: String) {
			strings[key] = value
		}

		override fun long(key: String, defaultValue: Long): Long = longs[key] ?: defaultValue

		override fun putLong(key: String, value: Long) {
			longs[key] = value
		}

		override fun boolean(key: String, defaultValue: Boolean): Boolean =
			booleans[key] ?: defaultValue

		override fun putBoolean(key: String, value: Boolean) {
			booleans[key] = value
		}

		override fun remove(key: String) {
			strings.remove(key)
			longs.remove(key)
			booleans.remove(key)
		}

		override fun keys(): Set<String> = strings.keys + longs.keys + booleans.keys
	}

	private fun legacyStore(): FakeStore = FakeStore().apply {
		strings["instanceUrl"] = "https://ab.example.com"
		strings["username"] = "agent"
		strings["authMethod"] = "Audiobookshelf"
		strings["absAccessToken"] = "enc:v1:access"
		strings["absRefreshToken"] = "enc:v1:refresh"
		strings["absUserId"] = "user-1"
		strings["customHeaders"] = "X-Test: 1"
		strings["proxyUrl"] = "http://proxy.example.com:8080"
		strings["alternateServerAddresses"] = """["http://10.0.0.2:13378"]"""
		booleans["dangerousSslNoopEnabled"] = true
		longs["lastFullSyncTime"] = 1_700_000_000_000L
	}

	@Test
	fun migratesTheOldSingleAccountIntoAccountNumberOne() {
		val store = legacyStore()
		val migration = LegacyAccountMigration(
			store = store,
			idFactory = { "account-1" },
			now = { 42L }
		)

		val outcome = assertNotNull(migration.run())
		assertEquals("account-1", outcome.account.id)
		assertEquals("https://ab.example.com", outcome.account.instanceUrl)
		assertEquals("agent", outcome.account.username)
		assertEquals("ab.example.com", outcome.account.label)
		assertEquals("audiobookshelf", outcome.account.serverType)
		assertEquals(42L, outcome.account.addedAt)

		// credentials moved as encrypted blobs, never re-encrypted
		assertEquals("enc:v1:access", store.string("account.account-1.absAccessToken"))
		assertEquals("enc:v1:refresh", store.string("account.account-1.absRefreshToken"))
		assertEquals("user-1", store.string("account.account-1.absUserId"))

		// connection settings moved too
		assertEquals("X-Test: 1", store.string("account.account-1.customHeaders"))
		assertEquals("http://proxy.example.com:8080", store.string("account.account-1.proxyUrl"))
		assertTrue(store.boolean("account.account-1.dangerousSslNoopEnabled"))
		assertEquals(1_700_000_000_000L, store.long("account.account-1.lastFullSyncTime"))

		// the account list, active account and the queue owner are recorded
		val accounts = AccountStore(store)
		assertEquals(listOf("account-1"), accounts.accounts.map { it.id })
		assertEquals("account-1", accounts.activeAccountId)
		assertEquals("account-1", accounts.legacyPlayerStateOwner())

		// old keys are gone
		LegacyAccountMigration.CREDENTIAL_KEYS.forEach { key ->
			assertFalse(key in store.keys(), "legacy key $key should be removed")
		}
		ACCOUNT_PREFERENCE_KEYS.forEach { (key, _) ->
			assertFalse(key in store.keys(), "legacy preference $key should be removed")
		}
	}

	@Test
	fun doesNothingWhenAccountsAlreadyExist() {
		val store = legacyStore()
		AccountStore(store).add(
			Account("existing", "Token", "https://music.example.com", "agent", "music.example.com")
		)

		assertNull(LegacyAccountMigration(store, idFactory = { "new" }).run())
		assertNull(store.string("account.new.absAccessToken").takeIf { it.isNotBlank() })
		assertEquals(
			listOf("existing"),
			AccountStore(store).accounts.map { it.id }
		)
	}

	@Test
	fun doesNothingOnAFreshInstall() {
		val store = FakeStore()
		assertNull(LegacyAccountMigration(store, idFactory = { "new" }).run())
		assertTrue(store.keys().isEmpty())
	}

	@Test
	fun doesNothingWhenOnlyUnrelatedPreferencesExist() {
		val store = FakeStore().apply {
			strings["theme"] = "default"
			longs["lastFullSyncTime"] = 123L
		}

		assertNull(LegacyAccountMigration(store, idFactory = { "new" }).run())
		assertEquals(123L, store.long("lastFullSyncTime"))
		assertTrue(AccountStore(store).accounts.isEmpty())
	}
}
