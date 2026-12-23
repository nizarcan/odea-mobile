/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.util

import android.os.SystemClock

class TTLLruCache<K, V>(
	private val maxSize: Int,
	private val defaultTtlMillis: Long = 60_000L,
	private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime
) {
	private data class CacheEntry<V>(
		val value: V,
		val expiryTimeMillis: Long
	)

	private val entries = object : LinkedHashMap<K, CacheEntry<V>>(16, 0.75f, true) {
		override fun removeEldestEntry(eldest: Map.Entry<K, CacheEntry<V>>) = size > maxSize
	}

	@Synchronized
	fun get(key: K): V? {
		val entry = entries[key] ?: return null

		if (elapsedRealtime() > entry.expiryTimeMillis) {
			entries.remove(key)
			return null
		}

		return entry.value
	}

	@Synchronized
	fun put(key: K, value: V, ttlMillis: Long = defaultTtlMillis) {
		entries[key] = CacheEntry(value, elapsedRealtime() + ttlMillis)
	}

	@Synchronized
	fun remove(key: K): V? = entries.remove(key)?.value

	@Synchronized
	fun clear() = entries.clear()

	@Synchronized
	fun size(): Int = entries.size
}
