/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.di

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CoverArtSizingTest {
	@Test
	fun serverSizedUrlsAreUsedAsIsWithAStableCacheKey() {
		val sized = sizedCoverArtUrl(
			baseUrl = "https://ab.nizarcan.dev/api/items/item-1/cover?width=1024",
			subsonicTargetSize = "200",
			serverSizedUrl = "https://ab.nizarcan.dev/api/items/item-1/cover?width=256",
			coverArtId = null
		)

		assertEquals("https://ab.nizarcan.dev/api/items/item-1/cover?width=256", sized.url)
		assertEquals(
			"https://ab.nizarcan.dev/api/items/item-1/cover?width=256#server-size",
			sized.cacheKey
		)
	}

	@Test
	fun sameBucketKeepsTheSameCacheKeyForDifferentDisplaySizes() {
		val small = sizedCoverArtUrl(
			baseUrl = "https://ab.nizarcan.dev/api/items/item-1/cover?width=1024",
			subsonicTargetSize = "100",
			serverSizedUrl = "https://ab.nizarcan.dev/api/items/item-1/cover?width=256",
			coverArtId = null
		)
		val slightlyBigger = sizedCoverArtUrl(
			baseUrl = "https://ab.nizarcan.dev/api/items/item-1/cover?width=1024",
			subsonicTargetSize = "200",
			serverSizedUrl = "https://ab.nizarcan.dev/api/items/item-1/cover?width=256",
			coverArtId = null
		)

		assertEquals(small.cacheKey, slightlyBigger.cacheKey)
	}

	@Test
	fun subsonicUrlsKeepTheSizeParameterAndCoverIdCacheKey() {
		val sized = sizedCoverArtUrl(
			baseUrl = "https://music.example.com/rest/getCoverArt.view?id=ar-1",
			subsonicTargetSize = "200",
			serverSizedUrl = null,
			coverArtId = "ar-1"
		)

		assertEquals(
			"https://music.example.com/rest/getCoverArt.view?id=ar-1&size=200",
			sized.url
		)
		assertEquals("ar-1#size=200", sized.cacheKey)
	}

	private fun largerThan(targetPx: Int, vararg cached: String) = largerCachedCoverArt(
		baseUrl = "https://music.example.com/rest/getCoverArt.view?id=ar-1",
		targetPx = targetPx,
		coverArtId = "ar-1",
		isCached = { it in cached }
	)

	@Test
	fun aLargerCachedCoverReplacesADownload() {
		val larger = largerThan(100, "ar-1#size=4096", "ar-1#size=512", "ar-1#size=50")

		assertEquals("ar-1#size=512", larger?.cacheKey)
		assertEquals(
			"https://music.example.com/rest/getCoverArt.view?id=ar-1&size=512",
			larger?.url
		)
	}

	@Test
	fun aSmallerCachedCoverIsNotUsed() {
		assertNull(largerThan(512, "ar-1#size=50", "ar-1#size=200", "ar-2#size=1024"))
	}

	@Test
	fun subsonicUrlsWithoutACoverIdUseTheUrlAsCacheKey() {
		val sized = sizedCoverArtUrl(
			baseUrl = "https://music.example.com/cover.jpg",
			subsonicTargetSize = "50",
			serverSizedUrl = null,
			coverArtId = null
		)

		assertEquals("https://music.example.com/cover.jpg?size=50", sized.url)
		assertEquals("https://music.example.com/cover.jpg#size=50", sized.cacheKey)
	}
}
