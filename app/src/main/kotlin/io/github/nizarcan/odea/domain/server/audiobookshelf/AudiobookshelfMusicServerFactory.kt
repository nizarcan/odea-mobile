/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf

import io.github.nizarcan.odea.domain.server.MusicServer
import io.github.nizarcan.odea.domain.server.MusicServerFactory
import io.github.nizarcan.odea.domain.server.ServerCredentials
import io.github.nizarcan.odea.domain.server.ServerException
import io.github.nizarcan.odea.preferences.AccountPreferences
import io.github.nizarcan.odea.util.network.OdeaDnsResolver
import io.github.nizarcan.odea.util.network.buildKtorEngine
import io.github.nizarcan.odea.util.network.buildOkHttpConfig
import io.github.nizarcan.odea.util.network.getProxyUrlOrNull
import java.util.concurrent.TimeUnit

class AudiobookshelfMusicServerFactory(
	private val accountPreferences: AccountPreferences,
	private val dnsResolver: OdeaDnsResolver
) : MusicServerFactory, AutoCloseable {
	private companion object {
		const val ABS_READ_TIMEOUT_SECONDS = 30L
	}

	override fun create(baseUrl: String, credentials: ServerCredentials): MusicServer {
		val absCredentials = credentials as? ServerCredentials.Audiobookshelf
			?: throw ServerException("Audiobookshelf requires Audiobookshelf credentials")

		return AudiobookshelfMusicServer(
			baseUrl = baseUrl,
			engine = buildEngine(),
			credentials = absCredentials
		)
	}

	suspend fun authenticate(
		baseUrl: String,
		username: String,
		password: String
	): ServerCredentials.Audiobookshelf = authenticateAudiobookshelf(
		baseUrl = baseUrl,
		engine = buildEngine(),
		username = username,
		password = password
	)

	private fun buildEngine() = buildKtorEngine(
		buildOkHttpConfig(
			proxyUrl = accountPreferences.proxyUrl.getProxyUrlOrNull(),
			trustAllCerts = accountPreferences.dangerousSslNoopEnabled,
			dnsResolver = dnsResolver
		)
			// the playback session endpoint can be slow on a busy server
			.readTimeout(ABS_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
			.build()
	)

	override fun close() {
		// Clients share the application-wide OkHttp ConnectionPool & Dispatcher via newBuilder().
	}
}
