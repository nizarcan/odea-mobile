/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.domain.server.subsonic

import dev.zt64.subsonic.client.SubsonicAuth
import dev.zt64.subsonic.client.SubsonicClient
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import ncan.skald.preferences.AccountPreferences
import ncan.skald.domain.server.MusicServer
import ncan.skald.domain.server.MusicServerFactory
import ncan.skald.domain.server.ServerCredentials
import okhttp3.OkHttpClient
import ncan.skald.util.network.SkaldDnsResolver
import ncan.skald.util.network.buildKtorEngine
import ncan.skald.util.network.createOkHttpClient
import ncan.skald.util.network.getProxyUrlOrNull

open class SubsonicMusicServerFactory(
	private val accountPreferences: AccountPreferences,
	private val dnsResolver: SkaldDnsResolver
) : MusicServerFactory, AutoCloseable {
	override fun create(baseUrl: String, credentials: ServerCredentials): MusicServer {
		val auth = when (credentials) {
			is ServerCredentials.Token -> SubsonicAuth.Token(
				username = credentials.username,
				password = credentials.password
			)

			is ServerCredentials.ApiKey -> SubsonicAuth.Key(apiKey = credentials.apiKey)
			else -> SubsonicAuth.None
		}

		return SubsonicMusicServer(
			client = createClient(baseUrl, auth),
			username = (credentials as? ServerCredentials.Token)?.username
		)
	}

	override suspend fun supportsApiKeyAuthentication(baseUrl: String): Boolean {
		val client = createClient(baseUrl, SubsonicAuth.None)
		return client.use { client ->
			client.getOpenSubsonicExtensions().any { extension ->
				extension.name == "apiKeyAuthentication" && extension.versions.contains(1)
			}
		}
	}

	private fun createClient(baseUrl: String, auth: SubsonicAuth) = SubsonicClient.Companion(
		baseUrl = baseUrl,
		auth = auth,
		client = USER_AGENT,
		clientConfig = {
			install(UserAgent) {
				agent = USER_AGENT
			}

			val customHeaders = accountPreferences.customHeadersMap()
			if (customHeaders.isNotEmpty()) {
				defaultRequest {
					customHeaders.forEach { (key, value) -> header(key, value) }
				}
			}
		},
		engine = buildKtorEngine(okHttpClient())
	)

	private fun okHttpClient() = createOkHttpClient(
		proxyUrl = accountPreferences.proxyUrl.getProxyUrlOrNull(),
		trustAllCerts = accountPreferences.dangerousSslNoopEnabled,
		dnsResolver
	)

	private companion object {
		const val USER_AGENT = "Skald"
	}

	override fun close() {
		// Clients share the application-wide OkHttp ConnectionPool & Dispatcher via newBuilder().
	}
}
