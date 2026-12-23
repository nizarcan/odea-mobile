/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class AccountStoreTest {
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

	private fun account(
		id: String,
		url: String = "https://music.example.com",
		username: String = "agent"
	) = Account(
		id = id,
		authMethodName = "Token",
		instanceUrl = url,
		username = username,
		label = serverHost(url)
	)

	@Test
	fun keysAreNamespacedPerAccount() {
		assertEquals("account.abc.password", AccountFiles.accountKey("abc", "password"))
		assertEquals("cache-abc.db", AccountFiles.databaseName("abc"))
		assertEquals("downloads/abc", AccountFiles.downloadsDirName("abc"))
		assertEquals("covers/abc", AccountFiles.coversDirName("abc"))
		assertEquals("player_state.abc", AccountFiles.playerStateKey("abc"))
		assertEquals("account.abc.", AccountFiles.accountKeyPrefix("abc"))
		assertEquals(AccountFiles.PENDING_KEY_PREFIX, AccountFiles.accountKeyPrefix(null))
	}

	@Test
	fun coverCacheKeysAreNamespacedByTheActiveAccount() {
		val store = FakeStore()
		val accounts = AccountStore(store)
		accounts.add(account("one"))
		accounts.add(account("two", url = "https://books.example.com"))
		accounts.setActiveAccountId("two")

		assertEquals("two|cover-1", accounts.coverCacheKey("two", "cover-1"))
		// same cover id from two servers never shares a cache entry
		assertTrue(
			accounts.coverCacheKey("one", "cover-1") !=
				accounts.coverCacheKey("two", "cover-1")
		)
	}

	@Test
	fun avatarCacheKeysStayTheSameForADay() {
		val accounts = AccountStore(FakeStore())
		val morning = Instant.parse("2026-05-01T06:00:00Z")
		val key = accounts.avatarCacheKey("account-1", "anna", morning)

		assertEquals(key, accounts.avatarCacheKey("account-1", "anna", morning + 12.hours))
		assertNotEquals(key, accounts.avatarCacheKey("account-1", "anna", morning + 24.hours))
		assertNotEquals(key, accounts.avatarCacheKey("account-1", "ben", morning))
		assertNotEquals(key, accounts.avatarCacheKey("account-2", "anna", morning))
		assertTrue(accounts.isAvatarCacheKey("account-1", key))
		assertFalse(accounts.isAvatarCacheKey("account-1", accounts.coverCacheKey("account-1", "al-1")))
	}

	@Test
	fun duplicateDetectionNormalisesTheUrlAndIgnoresTheExcludedAccount() {
		val store = FakeStore()
		val accounts = AccountStore(store)
		accounts.add(account("one", url = "https://music.example.com/"))

		assertNotNull(
			accounts.findDuplicate("music.example.com", "agent")
		)
		assertNotNull(
			accounts.findDuplicate("HTTPS://MUSIC.EXAMPLE.COM", " Agent ")
		)
		assertNull(accounts.findDuplicate("https://music.example.com", "someone-else"))
		assertNull(accounts.findDuplicate("https://other.example.com", "agent"))
		assertNull(
			accounts.findDuplicate(
				"https://music.example.com",
				"agent",
				excludingId = "one"
			)
		)
	}

	@Test
	fun removingAnAccountPicksTheNextOneOrNothing() {
		val store = FakeStore()
		val accounts = AccountStore(store)
		accounts.add(account("one"))
		accounts.add(account("two", url = "https://two.example.com"))
		accounts.add(account("three", url = "https://three.example.com"))
		accounts.setActiveAccountId("two")

		val next = accounts.remove("two")
		assertEquals("one", next)
		assertEquals("one", accounts.activeAccountId)
		assertEquals(listOf("one", "three"), accounts.accounts.map { it.id })

		assertEquals("three", accounts.remove("one"))
		assertEquals("three", accounts.activeAccountId)

		assertNull(accounts.remove("three"))
		assertNull(accounts.activeAccountId)
		assertTrue(accounts.accounts.isEmpty())
	}

	@Test
	fun removingANonActiveAccountKeepsTheActiveOne() {
		val store = FakeStore()
		val accounts = AccountStore(store)
		accounts.add(account("one"))
		accounts.add(account("two", url = "https://two.example.com"))
		accounts.setActiveAccountId("two")

		assertEquals("two", accounts.remove("one"))
		assertEquals("two", accounts.activeAccountId)
	}

	@Test
	fun accountRowsCarryTheirServerType() {
		assertEquals(ServerTypeLabel.Audiobookshelf, Account("a", "Audiobookshelf", "", "", "", null).typeLabel)
		assertEquals(ServerTypeLabel.Jellyfin, Account("a", "Jellyfin", "", "", "", null).typeLabel)
		assertEquals(ServerTypeLabel.Navidrome, account("a").copy(serverType = "navidrome").typeLabel)
		assertEquals(ServerTypeLabel.Subsonic, account("a").copy(serverType = "subsonic").typeLabel)
		assertEquals(ServerTypeLabel.Subsonic, account("a").typeLabel)
	}

	@Test
	fun hostAndDefaultLabelDropTheSchemeAndTrailingSlash() {
		assertEquals("music.ncan.dev", serverHost("https://music.ncan.dev/"))
		assertEquals("localhost:4533", serverHost("http://localhost:4533"))
		assertEquals("music.ncan.dev", defaultAccountLabel("https://music.ncan.dev/"))
	}
}
