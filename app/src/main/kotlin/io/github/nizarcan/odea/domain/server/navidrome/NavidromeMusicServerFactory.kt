/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.navidrome

import io.github.nizarcan.odea.preferences.AccountPreferences
import io.github.nizarcan.odea.domain.server.BulkSongServer
import io.github.nizarcan.odea.domain.server.MusicServer
import io.github.nizarcan.odea.domain.server.ServerCredentials
import io.github.nizarcan.odea.domain.server.ShareServer
import io.github.nizarcan.odea.domain.server.navidrome.api.NavidromeClient
import io.github.nizarcan.odea.domain.server.subsonic.SubsonicMusicServerFactory
import okhttp3.OkHttpClient
import io.github.nizarcan.odea.util.network.OdeaDnsResolver
import io.github.nizarcan.odea.util.network.buildKtorEngine
import io.github.nizarcan.odea.util.network.createOkHttpClient
import io.github.nizarcan.odea.util.network.getProxyUrlOrNull

class NavidromeMusicServerFactory(
	private val accountPreferences: AccountPreferences,
	private val dnsResolver: OdeaDnsResolver
) : SubsonicMusicServerFactory(
	accountPreferences, dnsResolver
), AutoCloseable {
	override fun create(baseUrl: String, credentials: ServerCredentials): MusicServer {
		val server = super.create(baseUrl, credentials)
		val token = credentials as? ServerCredentials.Token ?: return server
		val shares = server as? ShareServer ?: return server
		val bulkSongs = server as? BulkSongServer ?: return server

		val client = createOkHttpClient(
			proxyUrl = accountPreferences.proxyUrl.getProxyUrlOrNull(),
			trustAllCerts = accountPreferences.dangerousSslNoopEnabled,
			dnsResolver
		)
		val engine = buildKtorEngine(client)

		return NavidromeMusicServer(
			delegate = server,
			subsonicShares = shares,
			bulkSongs = bulkSongs,
			navidrome = NavidromeClient(
				baseUrl = baseUrl,
				username = token.username,
				password = token.password,
				engine = engine
			),
			baseUrl = baseUrl,
			username = token.username
		)
	}

	override fun close() {
		super.close()
	}
}
