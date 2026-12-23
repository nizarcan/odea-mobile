/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {
	@Test
	fun parsesTags() {
		assertEquals(listOf(0, 2, 0), AppVersion.parse("v0.2.0"))
		assertEquals(listOf(1, 10), AppVersion.parse("1.10"))
		assertEquals(listOf(0, 3, 0), AppVersion.parse("v0.3.0-beta.1"))
		assertNull(AppVersion.parse("nightly"))
		assertNull(AppVersion.parse(""))
	}

	@Test
	fun comparesSegmentsNumerically() {
		assertTrue(AppVersion.isNewer("v0.3.0", "v0.2.0"))
		assertTrue(AppVersion.isNewer("v0.2.10", "v0.2.9"))
		assertTrue(AppVersion.isNewer("v0.10.0", "v0.9.9"))
		assertTrue(AppVersion.isNewer("v1.0.0", "v0.99.99"))
		assertTrue(AppVersion.isNewer("v0.2.1", "v0.2"))
	}

	@Test
	fun sameOrOlderIsNotNewer() {
		assertFalse(AppVersion.isNewer("v0.2.0", "v0.2.0"))
		assertFalse(AppVersion.isNewer("v0.2", "v0.2.0"))
		assertFalse(AppVersion.isNewer("v0.1.9", "v0.2.0"))
		assertFalse(AppVersion.isNewer("v0.3.0", "garbage"))
	}
}
