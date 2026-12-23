/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.util.network

import androidx.core.net.toUri
import com.russhwolf.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.Interceptor
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.preferences.AccountPreferences
import io.github.nizarcan.odea.domain.manager.session.connectivity.ConnectivityManager
import io.github.nizarcan.odea.domain.manager.session.connectivity.NetworkStatus
import io.github.nizarcan.odea.util.TTLLruCache
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class OdeaDnsResolver(
	val accountPreferences: AccountPreferences,
	val settings: Settings,
	val connectivityManager: ConnectivityManager,
	accountStore: AccountStore,
	accountSession: AccountSession
) : Dns, AutoCloseable {
	private val instanceUrlKey = accountStore.credentialKey(accountSession.accountId, "instanceUrl")

	private val lookupCache = TTLLruCache<String, List<InetAddress>>(
		maxSize = 50,
		defaultTtlMillis = TimeUnit.MINUTES.toMillis(5)
	)
	private val hostLocks = ConcurrentHashMap<String, Any>()
	private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

	@Volatile
	private var cachedAddresses: List<String> = emptyList()
	@Volatile
	private var cachedHosts: List<String> = emptyList()
	@Volatile
	private var cachedHostMap: Map<String, String> = emptyMap()

	private fun refreshAlternateCacheIfNeeded(current: List<String>) {
		if (current === cachedAddresses || current == cachedAddresses) return
		val extractedHosts = current.map { it.extractHost() }
		val map = buildMap(extractedHosts.size) {
			for (i in extractedHosts.indices) {
				put(extractedHosts[i], current[i])
			}
		}
		cachedHosts = extractedHosts
		cachedHostMap = map
		cachedAddresses = current
	}

	init {
		scope.launch {
			connectivityManager.status
				.filter { it is NetworkStatus.NetworkAvailable || it is NetworkStatus.NetworkLost }
				.collect {
					invalidate()
				}
		}
	}

	override fun close() {
		scope.cancel()
		lookupCache.clear()
		hostLocks.clear()
	}

	/* shorthand for invalidating the lookup cache */
	fun invalidate() = lookupCache.clear()

	override fun lookup(hostname: String): List<InetAddress> {
		lookupCache.get(hostname)?.let { return it }

		val lock = hostLocks.getOrPut(hostname) { Any() }
		synchronized(lock) {
			lookupCache.get(hostname)?.let { return it }
			val toCache = resolve(hostname)
			lookupCache.put(hostname, toCache)
			return toCache
		}
	}

	fun resolve(hostname: String): List<InetAddress> {
		val serverDomain = settings.getString(instanceUrlKey, "").toUri().host
		val systemAddresses = Dns.SYSTEM.lookup(hostname)
		if (hostname != serverDomain) return systemAddresses
		val current = accountPreferences.alternateServerAddresses
		if (current.isEmpty()) return systemAddresses
		refreshAlternateCacheIfNeeded(current)

		val alternates = cachedHosts.mapNotNull {
			runCatching {
				InetAddress.getByName(it)
			}.getOrNull()
		}

		return (systemAddresses + alternates).sortedByDescending { it.isLocalOrPrivate() }
	}

	val requestInterceptor: Interceptor = Interceptor { chain ->
		var request = chain.request()
		val currentAlternates = accountPreferences.alternateServerAddresses
		if (currentAlternates.isEmpty()) {
			return@Interceptor chain.proceed(request)
		}

		refreshAlternateCacheIfNeeded(currentAlternates)
		val host = request.url.host
		val lookupResult = try {
			this@OdeaDnsResolver.lookup(host)
		} catch (_: Exception) {
			emptyList()
		}

		val localResolution = lookupResult.firstOrNull { it.isLocalOrPrivate() }
		val localHost = localResolution?.hostAddress?.let { cachedHostMap[it] }
		if (localResolution != null && localHost != null) {
			val scheme = localHost.extractScheme() ?: "http"
			val port = localHost.extractPort()
			val newUrl = request.url.newBuilder().build(scheme, port)
			request = request.newBuilder().url(newUrl).build()
		}

		chain.proceed(request)
	}

	private fun HttpUrl.Builder.build(scheme: String, port: Int? = null): HttpUrl {
		this.scheme(scheme)
		if (port != null) {
			this.port(port)
		}

		return this.build()
	}

	private fun String.extractScheme(): String? = this.substringBefore("://")
		.lowercase()
		.takeIf { it.isNotBlank() && this != it }

	private fun String.extractHost(): String = this.substringAfter("://").substringBefore(":")

	private fun String.extractPort(): Int? = this.substringAfterLast(":").toIntOrNull()
}

fun InetAddress.isLocalOrPrivate(): Boolean {
	return this.isLoopbackAddress || this.isSiteLocalAddress || this.isLinkLocalAddress
}
