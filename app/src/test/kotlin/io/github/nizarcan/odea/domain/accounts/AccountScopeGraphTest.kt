/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

import org.junit.After
import org.junit.Test
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.error.NoDefinitionFoundException
import org.koin.dsl.module
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Koin graph contract for the account split. The real Android modules cannot be instantiated on a
 * plain JVM (Context, Room, WorkManager), so this exercises the same root/scope shape with small
 * fakes: a root singleton must resolve without the account scope, while account definitions must
 * see the fixed session account id.
 */
class AccountScopeGraphTest {
	private class GlobalService
	private class AccountService(val accountId: String?, val global: GlobalService)

	private val modules = module {
		single { GlobalService() }
		scope<AccountSession> {
			scoped { AccountService(get<AccountSession>().accountId, get()) }
		}
	}

	@After
	fun tearDown() {
		runCatching { stopKoin() }
	}

	@Test
	fun rootSingletonsResolveWithoutAnAccountScope() {
		val koin = startKoin { modules(modules) }.koin

		// resolving root definitions must never pull an account scoped type
		assertEquals(GlobalService::class, koin.get<GlobalService>()::class)
	}

	@Test
	fun anAccountScopeIsCreatedForTheSessionAndBindsTheFixedAccountId() {
		val koin = startKoin { modules(modules) }.koin
		val accountScope = newSession(koin, "alpha")

		val service = accountScope.scope.get<AccountService>()

		assertEquals("alpha", service.accountId)
		assertEquals(GlobalService::class, service.global::class)
	}

	@Test
	fun accountDefinitionsAreNotVisibleFromTheRootScope() {
		startKoin { modules(modules) }

		assertFailsWith<NoDefinitionFoundException> {
			org.koin.core.context.GlobalContext.get().get<AccountService>()
		}
	}

	private fun newSession(koin: Koin, accountId: String?): AccountSession {
		val scope = koin.createScope<AccountSession>("test-session-${accountId ?: "none"}")
		return AccountSession(accountId, scope).also { scope.declare(it) }
	}
}
