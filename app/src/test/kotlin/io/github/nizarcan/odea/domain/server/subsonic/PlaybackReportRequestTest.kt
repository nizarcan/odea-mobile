/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.subsonic

import kotlinx.coroutines.runBlocking
import io.github.nizarcan.odea.domain.model.DomainPlaybackState
import io.github.nizarcan.odea.testing.FakeSubsonicServer
import io.github.nizarcan.odea.testing.SyncTestEnvironment
import org.junit.Test
import kotlin.test.assertEquals

class PlaybackReportRequestTest {
	@Test
	fun noReportLetsTheServerCountThePlayItself() {
		val server = FakeSubsonicServer()
		SyncTestEnvironment(server).use { environment ->
			runBlocking {
				DomainPlaybackState.entries.forEach { state ->
					environment.sessionManager.api.reportPlayback("song-1", 200_000, state)
				}
			}
		}

		val reports = server.requests.filter { it.endpoint == "reportPlayback" }
		assertEquals(DomainPlaybackState.entries.size, reports.size)
		assertEquals(setOf("true"), reports.map { it.params["ignoreScrobble"] }.toSet())
		assertEquals("stopped", reports.last().params["state"])
	}
}
