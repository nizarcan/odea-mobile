/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer.impl.cache

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * A [SimpleCache] may only be opened once per directory, so it stays process wide. Account
 * specific cache keys live in [StreamCacheManager], which is scoped to an account.
 */
@OptIn(UnstableApi::class)
class StreamCache(context: Context) {
	private companion object {
		const val MAX_CACHE_BYTES = (1024L * 5) * 1024 * 1024
	}

	private val cacheDirectory = File(context.cacheDir, "stream_cache")

	val cache: SimpleCache by lazy {
		SimpleCache(
			cacheDirectory,
			LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES),
			StandaloneDatabaseProvider(context)
		)
	}

	fun clear() {
		cache.keys.toList().forEach(cache::removeResource)
	}
}
