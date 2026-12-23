/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session

import io.github.nizarcan.odea.domain.model.DomainUser
import io.github.nizarcan.odea.domain.server.ServerExtension
import io.github.nizarcan.odea.domain.server.ServerInfo
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class SessionCacheTest {
	private val values = mutableMapOf<String, String>()

	private fun cache() = SessionCache(
		readValue = { values[it] ?: "" },
		writeValue = { key, value -> values[key] = value },
		removeValue = { values.remove(it) }
	)

	private val user = DomainUser(
		username = "agent",
		email = "agent@example.com",
		scrobblingEnabled = false,
		roles = setOf("admin")
	)

	private val info = ServerInfo(
		extensions = setOf(ServerExtension.SUBSONIC_CHAT),
		serverVersion = "0.54.0",
		version = "1.16.1",
		type = "navidrome",
		isOpenSubsonic = true
	)

	@Test
	fun cacheRoundTripsUserAndServerInfo() {
		cache().write(user, info)

		val restored = cache()
		assertEquals(user, restored.readUser())
		assertEquals(info, restored.readServerInfo())
	}

	@Test
	fun cacheIgnoresUnknownFields() {
		values["currentUser"] = """{"username":"agent","futureField":1}"""
		values["serverInfo"] = """{"type":"navidrome","futureField":true}"""

		val restored = cache()
		assertEquals("agent", restored.readUser()?.username)
		assertEquals("navidrome", restored.readServerInfo()?.type)
	}

	@Test
	fun corruptJsonMeansNoCache() {
		values["currentUser"] = "{not json"
		values["serverInfo"] = "[]"

		val restored = cache()
		assertNull(restored.readUser())
		assertNull(restored.readServerInfo())
	}

	@Test
	fun writingNullServerInfoRemovesTheStaleValue() {
		cache().write(user, info)
		cache().write(user, null)

		assertNull(cache().readServerInfo())
		assertEquals(user, cache().readUser())
	}

	@Test
	fun clearRemovesBothEntries() {
		cache().write(user, info)
		cache().clear()

		assertNull(cache().readUser())
		assertNull(cache().readServerInfo())
	}

	@Test
	fun storedCredentialsStartAuthenticatedWithCachedValues() {
		cache().write(user, info)

		val state = initialSessionState(
			hasStoredCredentials = true,
			cachedUser = cache().readUser(),
			cachedServerInfo = cache().readServerInfo()
		)

		val authenticated = assertIs<SessionState.Authenticated>(state)
		assertEquals(user, authenticated.currentUser)
		assertEquals(info, authenticated.serverInfo)
	}

	@Test
	fun storedCredentialsWithoutCacheStartAuthenticatedButEmpty() {
		val state = initialSessionState(
			hasStoredCredentials = true,
			cachedUser = cache().readUser(),
			cachedServerInfo = cache().readServerInfo()
		)

		val authenticated = assertIs<SessionState.Authenticated>(state)
		assertNull(authenticated.currentUser)
		assertNull(authenticated.serverInfo)
	}

	@Test
	fun missingCredentialsStartUnauthenticated() {
		val state = initialSessionState(
			hasStoredCredentials = false,
			cachedUser = user,
			cachedServerInfo = info
		)

		assertIs<SessionState.Unauthenticated>(state)
	}
}
