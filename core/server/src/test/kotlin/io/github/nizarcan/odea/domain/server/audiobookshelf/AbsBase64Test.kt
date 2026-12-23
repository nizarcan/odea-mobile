/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf

import io.github.nizarcan.odea.domain.server.audiobookshelf.api.AbsBase64
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.AudiobookshelfClient
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AbsBase64Test {
	@Test
	fun encodesGenreFiltersAsStandardBase64() {
		// ABS expects `filter=genres.<base64(genre)>`
		assertEquals("SGlzdG9yeQ==", AbsBase64.encode("History".toByteArray()))
		assertEquals(
			"QnVzaW5lc3MgJiBDYXJlZXJz",
			AbsBase64.encode("Business & Careers".toByteArray())
		)
		assertEquals("", AbsBase64.encode(ByteArray(0)))
	}

	@Test
	fun decodesBase64UrlWithoutPadding() {
		// {"exp":1796074318,"typ":"access"} encoded as base64url without padding
		val payload = "eyJleHAiOjE3OTYwNzQzMTgsInR5cCI6ImFjY2VzcyJ9"
		assertEquals(
			"""{"exp":1796074318,"typ":"access"}""",
			AbsBase64.decodeUrl(payload).decodeToString()
		)
	}

	@Test
	fun readsJwtExpiryClaim() {
		val token = "header.eyJleHAiOjE3OTYwNzQzMTgsInR5cCI6ImFjY2VzcyJ9.signature"
		assertEquals(1_796_074_318_000L, AudiobookshelfClient.tokenExpiryMillis(token))
		assertNull(AudiobookshelfClient.tokenExpiryMillis("not-a-jwt"))
	}

	@Test
	fun songIdsSurviveParsing() {
		val id = buildSongId("72abb7cf-9e9e-4084-9297-0dd0bcd1a53b", "15363261")
		assertEquals("72abb7cf-9e9e-4084-9297-0dd0bcd1a53b~15363261", id)

		val parsed = assertNotNull(parseSongId(id))
		assertEquals("72abb7cf-9e9e-4084-9297-0dd0bcd1a53b", parsed.itemId)
		assertEquals("15363261", parsed.ino)
	}
}
