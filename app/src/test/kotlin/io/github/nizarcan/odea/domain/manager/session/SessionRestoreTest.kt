/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import io.github.nizarcan.odea.testing.SyncTestEnvironment
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SessionRestoreTest {
	@Test
	fun aColdStartValidatesTheSessionWithOneServerAndOnePing() = SyncTestEnvironment().use { environment ->
		runBlocking {
			val sessionManager = environment.sessionManager
			val isReachable = sessionManager.serverProbe
				.check(CoroutineScope(Dispatchers.IO), networkChangedAt = null) {
					sessionManager.api.ping()
				}
				.isSuccess

			assertTrue(isReachable)
			assertEquals(1, environment.createdServers)
			assertEquals(
				listOf("ping", "getOpenSubsonicExtensions", "getUser"),
				environment.signInRequests + environment.server.requests.map { it.endpoint }
			)
		}
	}
}
