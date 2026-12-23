/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import io.github.nizarcan.odea.util.TTLLruCache
import kotlin.time.Duration.Companion.hours

/**
 * Remembers details the library sync does not include, so opening the same screen again does not
 * request them again. Failures are not remembered. Requests run in [scope]: leaving a screen does
 * not cancel one that another screen is waiting for.
 */
class MetadataCache(
	private val scope: CoroutineScope,
	maxSize: Int = 500,
	elapsedRealtime: () -> Long = SystemClock::elapsedRealtime
) {
	enum class Kind { AlbumInfo, ArtistInfo, PlaylistCoverAbsent, SongFilePath }

	private data class Key(val kind: Kind, val id: String)

	private class Entry(val value: Any?)

	private val entries = TTLLruCache<Key, Entry>(
		maxSize = maxSize,
		defaultTtlMillis = 24.hours.inWholeMilliseconds,
		elapsedRealtime = elapsedRealtime
	)
	private val running = mutableMapOf<Key, Deferred<Any?>>()

	suspend fun <T> get(kind: Kind, id: String, load: suspend () -> T): T {
		val key = Key(kind, id)
		val request = synchronized(running) {
			entries.get(key)?.let { return it.value.cast() }
			running[key] ?: request(key, load).also { running[key] = it }
		}
		request.start()
		return request.await().cast()
	}

	private fun request(key: Key, load: suspend () -> Any?): Deferred<Any?> {
		lateinit var request: Deferred<Any?>
		request = scope.async(start = CoroutineStart.LAZY) {
			try {
				val value = load()
				synchronized(running) {
					// invalidated meanwhile, the answer may be from before the change
					if (running[key] === request) entries.put(key, Entry(value))
				}
				value
			} finally {
				synchronized(running) {
					if (running[key] === request) running.remove(key)
				}
			}
		}
		return request
	}

	@Suppress("UNCHECKED_CAST")
	private fun <T> Any?.cast(): T = this as T

	/** Drops everything known about the item with this [id]. */
	fun invalidate(id: String) = synchronized(running) {
		Kind.entries.forEach { kind ->
			val key = Key(kind, id)
			entries.remove(key)
			running.remove(key)
		}
	}

	fun clear() = synchronized(running) {
		entries.clear()
		running.clear()
	}
}
