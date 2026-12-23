/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.subsonic

import dev.zt64.subsonic.client.SubsonicAuth
import dev.zt64.subsonic.client.SubsonicClient
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.github.nizarcan.odea.preferences.AccountPreferences
import io.github.nizarcan.odea.domain.server.MusicServer
import io.github.nizarcan.odea.domain.server.MusicServerFactory
import io.github.nizarcan.odea.domain.server.ServerCredentials
import okhttp3.OkHttpClient
import io.github.nizarcan.odea.util.network.OdeaDnsResolver
import io.github.nizarcan.odea.util.network.buildKtorEngine
import io.github.nizarcan.odea.util.network.createOkHttpClient
import io.github.nizarcan.odea.util.network.getProxyUrlOrNull

open class SubsonicMusicServerFactory(
	private val accountPreferences: AccountPreferences,
	private val dnsResolver: OdeaDnsResolver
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
		const val USER_AGENT = "Odea"
	}

	override fun close() {
		// Clients share the application-wide OkHttp ConnectionPool & Dispatcher via newBuilder().
	}
}
