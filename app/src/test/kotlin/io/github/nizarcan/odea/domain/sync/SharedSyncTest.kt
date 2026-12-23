/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SharedSyncTest {
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
	private val runs = AtomicInteger()
	private val started = CompletableDeferred<Unit>()
	private val gate = CompletableDeferred<Result<Unit>>()
	private val stopped = CompletableDeferred<Unit>()

	private val sharedSync = SharedSync(scope) { onProgress ->
		runs.incrementAndGet()
		onProgress(0.5f, 1)
		started.complete(Unit)
		try {
			gate.await()
		} finally {
			stopped.complete(Unit)
		}
	}

	@After
	fun tearDown() = scope.cancel()

	private fun runTest(block: suspend CoroutineScope.() -> Unit) = runBlocking {
		withTimeout(10_000) { block() }
	}

	@Test
	fun overlappingCallersShareOneRunAndItsResult() = runTest {
		val failure = IllegalStateException("offline")
		val callers = List(5) { async { sharedSync.joinOrStart() } }
		started.await()
		val late = async(start = CoroutineStart.UNDISPATCHED) {
			sharedSync.joinRunning()
		}

		gate.complete(Result.failure(failure))

		(callers + late).awaitAll().forEach { assertSame(failure, it?.exceptionOrNull()) }
		assertEquals(1, runs.get())
	}

	@Test
	fun aCallerAfterTheRunStartsANewOne() = runTest {
		gate.complete(Result.success(Unit))

		sharedSync.joinOrStart()
		assertNull(sharedSync.joinRunning())
		sharedSync.joinOrStart()

		assertEquals(2, runs.get())
	}

	@Test
	fun cancellingOneCallerKeepsTheRunAliveForTheOthers() = runTest {
		val leaving = async { sharedSync.joinOrStart() }
		started.await()
		val staying = async(start = CoroutineStart.UNDISPATCHED) {
			sharedSync.joinOrStart()
		}

		leaving.cancelAndJoin()
		gate.complete(Result.success(Unit))

		assertTrue(staying.await().isSuccess)
		assertEquals(1, runs.get())
	}

	@Test
	fun theRunStopsWhenItsLastCallerLeaves() = runTest {
		val only = async { sharedSync.joinOrStart() }
		started.await()

		only.cancelAndJoin()

		stopped.await()
		assertNull(sharedSync.joinRunning())
	}

	@Test
	fun closingTheScopeFailsTheCallersInsteadOfCancellingThem() = runTest {
		val caller = async { sharedSync.joinOrStart() }
		started.await()

		scope.cancel()

		assertTrue(caller.await().isFailure)
	}

	@Test
	fun callersThatJoinLateStillGetTheCurrentProgress() = runTest {
		val first = async { sharedSync.joinOrStart() }
		started.await()
		val progress = CompletableDeferred<Float>()
		val second = async { sharedSync.joinOrStart { value, _ -> progress.complete(value) } }

		assertEquals(0.5f, progress.await())

		gate.complete(Result.success(Unit))
		awaitAll(first, second)
	}
}
