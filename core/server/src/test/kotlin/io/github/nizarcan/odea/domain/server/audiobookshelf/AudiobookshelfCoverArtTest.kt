/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf

import org.junit.Test
import kotlin.test.assertEquals

class AudiobookshelfCoverArtTest {
	@Test
	fun mapsRequestedSizesOntoBuckets() {
		assertEquals(256, AudiobookshelfCoverArt.widthFor(0))
		assertEquals(256, AudiobookshelfCoverArt.widthFor(150))
		assertEquals(256, AudiobookshelfCoverArt.widthFor(256))
		assertEquals(512, AudiobookshelfCoverArt.widthFor(257))
		assertEquals(512, AudiobookshelfCoverArt.widthFor(512))
		assertEquals(1024, AudiobookshelfCoverArt.widthFor(513))
		assertEquals(1024, AudiobookshelfCoverArt.widthFor(1000))
		assertEquals(1024, AudiobookshelfCoverArt.widthFor(1024))
	}

	@Test
	fun capsAtTheLargestBucketAndDefaultsToIt() {
		assertEquals(1024, AudiobookshelfCoverArt.widthFor(2048))
		assertEquals(1024, AudiobookshelfCoverArt.widthFor(4096))
		assertEquals(1024, AudiobookshelfCoverArt.widthFor(null))
	}

	@Test
	fun replacesAnExistingWidthParameter() {
		assertEquals(
			"https://ab.nizarcan.dev/api/items/item-1/cover?width=256",
			AudiobookshelfCoverArt.withWidth(
				"https://ab.nizarcan.dev/api/items/item-1/cover?width=4096",
				150
			)
		)
	}

	@Test
	fun keepsOtherQueryParameters() {
		assertEquals(
			"https://ab.nizarcan.dev/api/items/item-1/cover?width=512&size=200",
			AudiobookshelfCoverArt.withWidth(
				"https://ab.nizarcan.dev/api/items/item-1/cover?width=400&size=200",
				300
			)
		)
	}

	@Test
	fun addsWidthToUrlsWithoutOne() {
		assertEquals(
			"https://ab.nizarcan.dev/api/items/item-1/cover?width=1024",
			AudiobookshelfCoverArt.withWidth(
				"https://ab.nizarcan.dev/api/items/item-1/cover",
				900
			)
		)
		assertEquals(
			"https://ab.nizarcan.dev/api/authors/author-1/image?width=512",
			AudiobookshelfCoverArt.withWidth(
				"https://ab.nizarcan.dev/api/authors/author-1/image",
				400
			)
		)
	}

	@Test
	fun appendsWidthAfterExistingParameters() {
		assertEquals(
			"https://ab.nizarcan.dev/api/items/item-1/cover?token=abc&width=256",
			AudiobookshelfCoverArt.withWidth(
				"https://ab.nizarcan.dev/api/items/item-1/cover?token=abc",
				100
			)
		)
	}
}
