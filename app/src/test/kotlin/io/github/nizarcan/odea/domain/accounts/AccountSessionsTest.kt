/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AccountSessionsTest {
	private class FakeStore : AccountKeyValueStore {
		val strings = mutableMapOf<String, String>()
		val longs = mutableMapOf<String, Long>()
		val booleans = mutableMapOf<String, Boolean>()

		override fun string(key: String, defaultValue: String): String =
			strings[key] ?: defaultValue

		override fun putString(key: String, value: String) {
			strings[key] = value
		}

		override fun long(key: String, defaultValue: Long): Long = longs[key] ?: defaultValue

		override fun putLong(key: String, value: Long) {
			longs[key] = value
		}

		override fun boolean(key: String, defaultValue: Boolean): Boolean =
			booleans[key] ?: defaultValue

		override fun putBoolean(key: String, value: Boolean) {
			booleans[key] = value
		}

		override fun remove(key: String) {
			strings.remove(key)
			longs.remove(key)
			booleans.remove(key)
		}

		override fun keys(): Set<String> = strings.keys + longs.keys + booleans.keys
	}

	private class Marker

	private fun account(id: String) = Account(
		id = id,
		authMethodName = "Token",
		instanceUrl = "https://$id.example.com",
		username = "agent",
		label = id
	)

	private fun store(vararg ids: String): AccountStore {
		val store = AccountStore(FakeStore())
		store.setAccounts(ids.map(::account))
		store.setActiveAccountId(ids.firstOrNull())
		return store
	}

	private fun sessions(accountStore: AccountStore): Pair<AccountSessions, () -> Unit> {
		val koin = startKoin {
			modules(
				module {
					single { accountStore }
					scope<AccountSession> {
						scoped { Marker() }
					}
				}
			)
		}.koin

		val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
		val sessions = AccountSessions(
			koin = koin,
			accountStore = accountStore,
			dispatcher = Dispatchers.Unconfined,
			internalScope = scope
		)
		return sessions to { stopKoin() }
	}

	@Test
	fun switchingToTheSameAccountIsANoOp() = runBlocking {
		val store = store("one", "two")
		val (sessions, stop) = sessions(store)
		try {
			val before = sessions.current.value
			sessions.switchTo("one")
			assertSame(before, sessions.current.value)
			assertTrue(before.key == sessions.current.value.key)
		} finally {
			stop()
		}
	}

	@Test
	fun switchOpensANewSessionAndWritesTheActiveIdFirst() = runBlocking {
		val store = store("one", "two", "three")
		val (sessions, stop) = sessions(store)
		try {
			val first = sessions.current.value
			val activeAtEmit = mutableListOf<Pair<String?, String?>>()
			val job = launch {
				sessions.current.toList().forEach { session ->
					activeAtEmit += session.accountId to store.activeAccountId
				}
			}

			sessions.switchTo("two")
			val second = sessions.current.value
			assertEquals("two", second.accountId)
			assertEquals("two", store.activeAccountId)
			assertFalse(first.key == second.key)
			assertFalse(first.released)

			sessions.switchTo("three")
			assertEquals("three", sessions.current.value.accountId)
			assertEquals("three", store.activeAccountId)

			job.cancel()
			assertTrue(activeAtEmit.all { (emitted, active) -> emitted == active })
		} finally {
			stop()
		}
	}

	@Test
	fun releaseIsIdempotentAndCompletesAwaitReleased() = runBlocking {
		val store = store("one", "two")
		val (sessions, stop) = sessions(store)
		try {
			val first = sessions.current.value
			sessions.switchTo("two")

			val waiting = async { sessions.awaitReleased(first) }
			sessions.release(first)
			sessions.release(first)
			withTimeout(1_000) { waiting.await() }

			assertTrue(first.released)
			assertTrue(first.scope.closed)
		} finally {
			stop()
		}
	}

	@Test
	fun theLiveSessionIsNeverReleased() = runBlocking {
		val store = store("one")
		val (sessions, stop) = sessions(store)
		try {
			val current = sessions.current.value
			sessions.release(current)
			assertFalse(current.released)
			assertTrue(current.scope.isNotClosed())
		} finally {
			stop()
		}
	}

	@Test
	fun sessionsTrackInstantiatedHeavyClasses() = runBlocking {
		val store = store("one")
		val (sessions, stop) = sessions(store)
		try {
			val session = sessions.current.value
			val marker = session.scope.get<Marker>()
			session.track(marker)

			assertSame(marker, session.createdOrNull(Marker::class))
		} finally {
			stop()
		}
	}
}
