/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.util.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.ProxyBuilder
import io.ktor.client.engine.ProxyConfig
import io.ktor.client.engine.http
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.OkHttpClient
import io.github.nizarcan.odea.preferences.AccountPreferences
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager

val PROXY_URL_REGEX = Regex("(socks[4-5]?|https?)?://(.+):?(\\d+)")

fun String.getProxyUrlOrNull(): String? {
	return this.trim().takeIf { PROXY_URL_REGEX.matches(it) }
}

fun createSSLSocketFactory(trustManagers: Array<TrustManager>): SSLSocketFactory? {
	return SSLContext.getInstance("SSL").also {
		it.init(null, trustManagers, SecureRandom())
	}.socketFactory
}

private val sharedOkHttpClient: OkHttpClient by lazy {
	OkHttpClient.Builder()
		.connectTimeout(10, TimeUnit.SECONDS)
		.build()
}

fun buildKtorEngine(
	okHttpClient: OkHttpClient
): HttpClientEngine {
	return OkHttp.create {
		preconfigured = okHttpClient
	}
}

fun buildOkHttpConfig(
	proxyUrl: String? = null,
	trustAllCerts: Boolean = false,
	dnsResolver: Dns? = null,
	customHeaders: Map<String, String>? = null
): OkHttpClient.Builder {
	return sharedOkHttpClient.newBuilder().apply {
		proxyUrl?.let {
			proxy(extractProxyConfigFromUrl(it))
		}

		connectTimeout(10, TimeUnit.SECONDS)

		if (trustAllCerts) {
			val noopTrustManager = NoopTrustManager()
			createSSLSocketFactory(
				arrayOf(noopTrustManager)
			)?.let {
				sslSocketFactory(it, noopTrustManager)
			}
		}

		dnsResolver?.let {
			dns(it)
			if (it is OdeaDnsResolver) {
				this.addInterceptor(it.requestInterceptor)
			}
		}

		if (!customHeaders.isNullOrEmpty()) {
			addInterceptor {
				val request = it.request()
					.newBuilder()
					.apply {
						customHeaders.forEach(::header)
					}.build()

				it.proceed(request)
			}
		}
	}
}

// media3's ktor data source is bugged
fun createOkHttpClient(
	proxyUrl: String?,
	trustAllCerts: Boolean,
	dnsResolver: Dns? = null,
	customHeaders: Map<String, String>? = null,
	maxRequestsPerHost: Int? = null
): OkHttpClient {
	return buildOkHttpConfig(
		proxyUrl,
		trustAllCerts,
		dnsResolver,
		customHeaders
	).apply {
		if (maxRequestsPerHost != null) {
			dispatcher(
				Dispatcher().apply { this.maxRequestsPerHost = maxRequestsPerHost }
			)
		}
	}.build()
}

fun createHttpClient(
	trustAllCerts: Boolean = false,
	customHeaders: Map<String, String>? = null,
	proxyUrl: String? = null,
	dnsResolver: Dns? = null,
	maxRequestsPerHost: Int? = null
): HttpClient {
	val engine = buildKtorEngine(
		createOkHttpClient(
			proxyUrl,
			trustAllCerts,
			dnsResolver,
			maxRequestsPerHost = maxRequestsPerHost
		)
	)
	val block: HttpClientConfig<*>.() -> Unit = {
		if (customHeaders?.isNotEmpty() == true) {
			defaultRequest {
				customHeaders.forEach { (key, value) -> header(key, value) }
			}
		}
	}

	return HttpClient(engine, block)
}

fun extractProxyConfigFromUrl(url: String): ProxyConfig? {
	if (url.startsWith("http")) {
		return ProxyBuilder.http(url)
	} else if (url.startsWith("socks")) {
		val match = PROXY_URL_REGEX.matchEntire(url)

		if (match?.groupValues?.isNotEmpty() == true) {
			val port = match.groupValues.getOrNull(1)?.toIntOrNull()

			return ProxyBuilder.socks(
				match.groupValues[0],
				port ?: 1080
			)
		}
	}
	return null
}

fun createHttpClientWithPreferences(
	accountPreferences: AccountPreferences,
	dnsResolver: OdeaDnsResolver,
	maxRequestsPerHost: Int? = null
): HttpClient {
	return createHttpClient(
		accountPreferences.dangerousSslNoopEnabled,
		accountPreferences.customHeadersMap(),
		accountPreferences.proxyUrl,
		dnsResolver,
		maxRequestsPerHost = maxRequestsPerHost
	)
}
