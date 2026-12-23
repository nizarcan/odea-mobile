/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.di

import coil3.memory.MemoryCache
import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers which size bucket produced the bitmap stored under a size independent memory key.
 *
 * Coil can't tell this on its own: covers are resized by the server, so a 200px thumbnail decodes
 * without sampling and Coil treats it as the full size image, happily stretching it into a 1024px
 * slot. Entries are matched against the cached bitmap's dimensions so a stale record (another
 * request replaced the bitmap, or it was evicted and reloaded) is never trusted.
 */
internal class CoverResolutionTracker {
	private data class Entry(val loadedPx: Int, val width: Int, val height: Int)

	private val entries = ConcurrentHashMap<MemoryCache.Key, Entry>()

	fun canReuse(key: MemoryCache.Key, cachedWidth: Int, cachedHeight: Int, requiredPx: Int): Boolean {
		val entry = entries[key] ?: return false
		return entry.width == cachedWidth && entry.height == cachedHeight && entry.loadedPx >= requiredPx
	}

	fun record(key: MemoryCache.Key, loadedPx: Int, width: Int, height: Int) {
		entries[key] = Entry(loadedPx, width, height)
	}

	fun forget(key: MemoryCache.Key) {
		entries.remove(key)
	}

	companion object {
		/** Requests without a pixel size load the original image. */
		const val ORIGINAL_PX = Int.MAX_VALUE
	}
}
