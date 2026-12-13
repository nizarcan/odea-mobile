/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.domain.server.navidrome

import ncan.skald.preferences.AccountPreferences
import ncan.skald.domain.server.MusicServer
import ncan.skald.domain.server.ServerCredentials
import ncan.skald.domain.server.ShareServer
import ncan.skald.domain.server.navidrome.api.NavidromeClient
import ncan.skald.domain.server.subsonic.SubsonicMusicServerFactory
import okhttp3.OkHttpClient
import ncan.skald.util.network.SkaldDnsResolver
import ncan.skald.util.network.buildKtorEngine
import ncan.skald.util.network.createOkHttpClient
import ncan.skald.util.network.getProxyUrlOrNull

class NavidromeMusicServerFactory(
	private val accountPreferences: AccountPreferences,
	private val dnsResolver: SkaldDnsResolver
) : SubsonicMusicServerFactory(
	accountPreferences, dnsResolver
), AutoCloseable {
	override fun create(baseUrl: String, credentials: ServerCredentials): MusicServer {
		val server = super.create(baseUrl, credentials)
		val token = credentials as? ServerCredentials.Token ?: return server
		val shares = server as? ShareServer ?: return server

		val client = createOkHttpClient(
			proxyUrl = accountPreferences.proxyUrl.getProxyUrlOrNull(),
			trustAllCerts = accountPreferences.dangerousSslNoopEnabled,
			dnsResolver
		)
		val engine = buildKtorEngine(client)

		return NavidromeMusicServer(
			delegate = server,
			subsonicShares = shares,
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
