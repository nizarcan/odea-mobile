/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.di

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.accounts.AccountSessions
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.Koin
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.definition.BeanDefinition
import org.koin.core.error.DefinitionParameterException
import org.koin.core.error.NoParameterFoundException
import org.koin.core.instance.InstanceFactory
import org.koin.core.scope.Scope
import kotlin.reflect.KClass
import org.junit.Assert.assertTrue

/**
 * Resolves the real Koin graph on a device. The JVM tests use fakes, which cannot catch a `get()`
 * whose inferred type is an interface or supertype that was never registered (e.g. `Dns` instead
 * of `OdeaDnsResolver`).
 */
@RunWith(AndroidJUnit4::class)
@OptIn(KoinInternalApi::class)
class KoinGraphInstrumentedTest {
	private val failures = mutableListOf<String>()
	private val skipped = mutableListOf<String>()
	private val resolved = mutableSetOf<String>()

	@Test
	fun theRealGraphResolvesForRootAndAnAccountScope() {
		val koin: Koin = org.koin.core.context.GlobalContext.get()
		val rootQualifier = koin.scopeRegistry.rootScope.scopeQualifier
		val factories = koin.instanceRegistry.instances.values
			.distinct()
			.filter { it.beanDefinition.scopeQualifier != null }

		val rootFactories = factories.filter { it.beanDefinition.scopeQualifier == rootQualifier }
		val accountFactories = factories.filter {
			it.beanDefinition.scopeQualifier != rootQualifier
		}
		val sessions = koin.get<AccountSessions>()
		val session: AccountSession = sessions.openSessionForTesting(null)
		val accountScope = session.scope
		val instrumentation = InstrumentationRegistry.getInstrumentation()

		// several managers must be created and torn down on the main thread
		instrumentation.runOnMainSync {
			try {
				resolveAll(koin.scopeRegistry.rootScope, rootFactories)
				resolveAll(accountScope, accountFactories)
			} finally {
				runCatching { sessions.release(session) }
					.onFailure { failures += "release(${session.accountId}) -> ${it.describe()}" }
			}
		}

		listOf(
			"io.github.nizarcan.odea.playback.PlayerRepository",
			"io.github.nizarcan.odea.playback.exoplayer.ExoStateHolder",
			"io.github.nizarcan.odea.domain.manager.session.SessionManager"
		).forEach { type ->
			assertTrue("Critical scoped type was not resolved: $type", type in resolved)
		}

		val skippedReport = "Koin graph skipped definitions:\n" +
			skipped.joinToString("\n") { " - $it" }
		println(skippedReport)
		android.util.Log.i("KoinGraph", skippedReport)

		assertTrue("The test account scope was not closed", accountScope.closed)
		assertTrue(
			buildString {
				appendLine("Koin graph resolution failed:")
				failures.forEach { appendLine(" - $it") }
				appendLine()
				appendLine("Skipped definitions that need ParametersHolder values:")
				skipped.forEach { appendLine(" - $it") }
			},
			failures.isEmpty()
		)
	}

	private fun resolveAll(scope: Scope, factories: List<InstanceFactory<*>>) {
		factories.forEach { factory ->
			val definition = factory.beanDefinition
			val name = definition.displayName()
			if (definition.isWorker()) {
				skipped += name
				return@forEach
			}
			try {
				resolve(scope, definition)
				definition.primaryType.qualifiedName?.let(resolved::add)
			} catch (e: Throwable) {
				if (e.isParameterProblem()) {
					skipped += name
				} else {
					failures += "$name -> ${e.describe()}"
				}
			}
		}
	}

	@Suppress("UNCHECKED_CAST")
	private fun resolve(scope: Scope, definition: BeanDefinition<*>) {
		scope.get<Any>(
			definition.primaryType as KClass<Any>,
			definition.qualifier
		)
	}

	private fun BeanDefinition<*>.isWorker(): Boolean =
		secondaryTypes.contains(androidx.work.ListenableWorker::class)

	private fun BeanDefinition<*>.displayName(): String {
		val type = primaryType.qualifiedName ?: primaryType.toString()
		val qualifierName = qualifier?.toString()
		return if (qualifierName == null) type else "$type ($qualifierName)"
	}

	private fun Throwable.isParameterProblem(): Boolean =
		generateSequence(this) { it.cause }.any {
			it is NoParameterFoundException || it is DefinitionParameterException
		}

	private fun Throwable.describe(): String {
		val deepest = generateSequence(this) { it.cause }.last()
		val head = generateSequence(this) { it.cause }
			.mapNotNull { it.message }
			.take(3)
			.joinToString(" <- ")
		return "${deepest::class.java.simpleName}: $head"
	}
}
