/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.subsonic

import dev.zt64.subsonic.client.SubsonicAuth
import dev.zt64.subsonic.client.SubsonicClient
import kotlinx.coroutines.runBlocking
import io.github.nizarcan.odea.testing.FakeSubsonicServer
import org.junit.Test
import kotlin.test.assertEquals

class ChatProbeTest {
	private fun chatProbes(serverType: String): Int {
		val server = FakeSubsonicServer().also { it.serverType = serverType }
		val client = SubsonicClient(
			baseUrl = "http://localhost",
			auth = SubsonicAuth.None,
			engine = server.engine
		)
		client.use { runBlocking { SubsonicMusicServer(it, username = "agent").serverInfo() } }
		return server.count("getChatMessages")
	}

	@Test
	fun navidromeIsNotAskedForChatMessages() = assertEquals(0, chatProbes("navidrome"))

	@Test
	fun otherServersAreStillAskedForChatMessages() = assertEquals(1, chatProbes("gonic"))
}
