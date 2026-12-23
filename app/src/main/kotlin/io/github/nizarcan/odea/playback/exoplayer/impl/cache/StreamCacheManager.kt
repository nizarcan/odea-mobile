/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer.impl.cache

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.util.xxHash32

@OptIn(UnstableApi::class)
class StreamCacheManager(
	private val streamCache: StreamCache,
	private val sessionManager: SessionManager
) {
	private companion object {
		const val CACHE_KEY_VERSION = "v2"
	}

	val cache: SimpleCache
		get() = streamCache.cache

	val size: Long
		get() = cache.cacheSpace

	fun getSongFileSize(songId: String): Long? {
		return ContentMetadata.getContentLength(cache.getContentMetadata(keyFor(songId)))
			.takeIf { it != C.LENGTH_UNSET.toLong() }
	}

	@Volatile
	private var cachedServerKey: String? = null
	@Volatile
	private var cachedServerHash: String = ""

	private fun serverHash(): String {
		val server = "${sessionManager.instanceUrl}:${sessionManager.username}"
		if (server == cachedServerKey) return cachedServerHash
		val hash = server.xxHash32()
		cachedServerHash = hash
		cachedServerKey = server
		return hash
	}

	fun keyFor(songId: String, bitrateKbps: Int = 0, format: String? = null): String {
		return "$CACHE_KEY_VERSION/${serverHash()}/$songId|$bitrateKbps|${format.orEmpty()}"
	}

	fun clear() {
		streamCache.clear()
	}
}
