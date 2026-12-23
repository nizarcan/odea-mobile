/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.di

import coil3.memory.MemoryCache
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoverResolutionTrackerTest {
	private val key = MemoryCache.Key("account|al-1")

	@Test
	fun unknownEntriesAreNotReused() {
		val tracker = CoverResolutionTracker()

		assertFalse(tracker.canReuse(key, 200, 200, requiredPx = 50))
	}

	@Test
	fun thumbnailIsNotReusedForALargerBucket() {
		val tracker = CoverResolutionTracker()
		tracker.record(key, loadedPx = 200, width = 200, height = 200)

		assertTrue(tracker.canReuse(key, 200, 200, requiredPx = 200))
		assertTrue(tracker.canReuse(key, 200, 200, requiredPx = 100))
		assertFalse(tracker.canReuse(key, 200, 200, requiredPx = 1024))
		assertFalse(tracker.canReuse(key, 200, 200, requiredPx = CoverResolutionTracker.ORIGINAL_PX))
	}

	@Test
	fun smallOriginalsLoadedForALargeBucketAreReused() {
		val tracker = CoverResolutionTracker()
		// server had nothing bigger than 150px, but it was fetched for the 1024 bucket
		tracker.record(key, loadedPx = 1024, width = 150, height = 150)

		assertTrue(tracker.canReuse(key, 150, 150, requiredPx = 1024))
	}

	@Test
	fun recordForADifferentBitmapIsNotTrusted() {
		val tracker = CoverResolutionTracker()
		tracker.record(key, loadedPx = 1024, width = 1024, height = 1024)

		// a concurrent thumbnail load replaced the cached bitmap
		assertFalse(tracker.canReuse(key, 200, 200, requiredPx = 1024))
	}

	@Test
	fun forgottenEntriesAreNotReused() {
		val tracker = CoverResolutionTracker()
		tracker.record(key, loadedPx = 1024, width = 1024, height = 1024)
		tracker.forget(key)

		assertFalse(tracker.canReuse(key, 1024, 1024, requiredPx = 200))
	}
}
