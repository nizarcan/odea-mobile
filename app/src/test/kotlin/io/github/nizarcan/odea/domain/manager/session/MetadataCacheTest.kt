/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import io.github.nizarcan.odea.domain.manager.session.MetadataCache.Kind
import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours

@OptIn(ExperimentalCoroutinesApi::class)
class MetadataCacheTest {
	private var now = 0L
	private var requests = 0

	private suspend fun MetadataCache.load(id: String, value: String? = "value") =
		get(Kind.AlbumInfo, id) {
			requests++
			value
		}

	@Test
	fun anAnswerIsKeptForADay() = runTest {
		val cache = MetadataCache(backgroundScope) { now }
		cache.load("a")
		now += 23.hours.inWholeMilliseconds
		assertEquals("value", cache.load("a", "newer"))
		assertEquals(1, requests)

		now += 2.hours.inWholeMilliseconds
		assertEquals("newer", cache.load("a", "newer"))
		assertEquals(2, requests)
	}

	@Test
	fun aMissingValueIsAnAnswerToo() = runTest {
		val cache = MetadataCache(backgroundScope) { now }
		assertNull(cache.load("a", null))
		assertNull(cache.load("a", "value"))
		assertEquals(1, requests)
	}

	@Test
	fun theLeastRecentlyUsedAnswerIsDropped() = runTest {
		val cache = MetadataCache(backgroundScope, maxSize = 2) { now }
		cache.load("a")
		cache.load("b")
		cache.load("a")
		cache.load("c")
		assertEquals(3, requests)

		cache.load("a")
		assertEquals(3, requests)
		cache.load("b")
		assertEquals(4, requests)
	}

	@Test
	fun simultaneousReadersShareARequestThatOutlivesTheFirst() = runTest {
		val cache = MetadataCache(backgroundScope) { now }
		val gate = CompletableDeferred<Unit>()
		suspend fun read() = cache.get(Kind.AlbumInfo, "a") {
			requests++
			gate.await()
			"value"
		}

		val first = async { read() }
		val second = async { read() }
		runCurrent()
		first.cancelAndJoin()
		gate.complete(Unit)

		assertEquals("value", second.await())
		assertEquals(1, requests)
	}

	@Test
	fun aFailureIsNotRemembered() = runTest {
		val scope = CoroutineScope(backgroundScope.coroutineContext + SupervisorJob())
		val cache = MetadataCache(scope) { now }
		assertFailsWith<IOException> {
			cache.get(Kind.AlbumInfo, "a") { throw IOException("offline") }
		}
		assertEquals("value", cache.load("a"))
	}

	@Test
	fun anAnswerFromBeforeAChangeIsNotRemembered() = runTest {
		val cache = MetadataCache(backgroundScope) { now }
		val gate = CompletableDeferred<Unit>()
		val early = async {
			cache.get(Kind.AlbumInfo, "a") {
				gate.await()
				"old"
			}
		}
		runCurrent()
		cache.invalidate("a")
		gate.complete(Unit)

		assertEquals("old", early.await())
		assertEquals("new", cache.load("a", "new"))
	}
}
