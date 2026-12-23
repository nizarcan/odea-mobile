/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session.connectivity

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ServerProbeTest {
	private var pings = 0

	private fun probeTest(block: suspend TestScope.(ServerProbe) -> Unit) = runTest {
		block(ServerProbe { currentTime })
	}

	private suspend fun TestScope.check(
		probe: ServerProbe,
		networkChangedAt: Long? = null,
		error: Exception? = null
	) = probe.check(backgroundScope, networkChangedAt) {
		pings++
		delay(500)
		error?.let { throw it }
	}

	@Test
	fun aRunningSignInAnswersTheCheck() = probeTest { probe ->
		launch { probe.record { delay(1_000) } }
		advanceTimeBy(300)

		assertTrue(check(probe).isSuccess)
		assertEquals(1_000, currentTime)
		assertEquals(0, pings)
	}

	@Test
	fun aSignInThatCannotReachTheServerAnswersTheCheckToo() = probeTest { probe ->
		launch {
			runCatching {
				probe.record {
					delay(10_000)
					throw IOException("timeout")
				}
			}
		}
		advanceTimeBy(300)

		assertTrue(check(probe).isFailure)
		assertEquals(10_000, currentTime)
		assertEquals(0, pings)
	}

	@Test
	fun checksShortlyAfterAnAnswerSendNothing() = probeTest { probe ->
		repeat(3) {
			assertTrue(check(probe).isSuccess)
			delay(1_000)
		}
		assertEquals(1, pings)

		delay(6_000)
		check(probe)
		assertEquals(2, pings)
	}

	@Test
	fun aChangedNetworkIsCheckedRightAway() = probeTest { probe ->
		check(probe)
		delay(100)
		val changedAt = currentTime
		delay(300)

		assertTrue(check(probe, changedAt, IOException("unreachable")).isFailure)
		assertEquals(2, pings)
	}

	@Test
	fun aCheckOnANewNetworkDoesNotWaitForARequestStuckOnTheOldOne() = probeTest { probe ->
		val stuck = backgroundScope.launch { probe.record { delay(60_000) } }
		runCurrent()
		delay(100)
		val changedAt = currentTime
		delay(300)

		assertTrue(check(probe, changedAt).isSuccess)
		assertEquals(900, currentTime)
		assertFalse(stuck.isCompleted)
	}

	@Test
	fun aFailedCheckIsRepeated() = probeTest { probe ->
		assertTrue(check(probe, error = IOException("unreachable")).isFailure)
		assertTrue(check(probe).isSuccess)
		assertEquals(2, pings)
	}

	@Test
	fun aCheckThatReplacesARunningOneSharesItsPing() = probeTest { probe ->
		val first = async { check(probe) }
		runCurrent()
		first.cancelAndJoin()

		assertTrue(check(probe).isSuccess)
		assertEquals(1, pings)
	}

	@Test
	fun anotherServerAddressIsCheckedAgain() = probeTest { probe ->
		check(probe)
		probe.reset()
		check(probe)
		assertEquals(2, pings)
	}

	@Test
	fun onlyARealNetworkChangeInvalidatesAnAnswer() {
		val wifi = NetworkSummary(network = "wifi", validated = true, metered = false)

		assertTrue(wifi.copy(network = null, validated = false).invalidates(wifi))
		assertTrue(wifi.copy(network = "mobile").invalidates(wifi))
		assertTrue(wifi.copy(validated = false).invalidates(wifi))
		assertFalse(wifi.copy(metered = true).invalidates(wifi))
		assertFalse(wifi.invalidates(wifi.copy(validated = false)))
	}
}
