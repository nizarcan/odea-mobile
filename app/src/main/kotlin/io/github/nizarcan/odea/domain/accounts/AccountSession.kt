/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import kotlinx.coroutines.CompletableDeferred
import org.koin.core.scope.Scope
import java.util.Collections
import kotlin.reflect.KClass

/**
 * Everything that belongs to one account lives in this Koin scope. The UI tree is bound to a
 * session, and switching accounts opens a new one while the old tree fades out.
 *
 * The account id is fixed for the lifetime of the session. Scoped classes read it here instead of
 * [AccountStore.activeAccountId], so a switch in progress cannot redirect old writes to the new
 * account.
 */
class AccountSession(
	val accountId: String?,
	val scope: Scope
) : ViewModelStoreOwner {
	override val viewModelStore = ViewModelStore()

	/** Unique per opened scope, so re-opening the same account still builds a fresh tree. */
	val key: String
		get() = scope.id

	private val created = Collections.synchronizedMap(mutableMapOf<KClass<*>, Any>())
	private val releaseSignal = CompletableDeferred<Unit>()

	@Volatile
	var released: Boolean = false
		private set

	/**
	 * Koin has no public "was this scoped definition instantiated?" check. Heavy classes register
	 * themselves here so an account switch does not create a player just to tear it down.
	 */
	fun <T : Any> track(value: T): T {
		created[value::class] = value
		return value
	}

	@Suppress("UNCHECKED_CAST")
	fun <T : Any> createdOrNull(type: KClass<T>): T? = created[type] as T?

	internal fun markReleased() {
		released = true
		releaseSignal.complete(Unit)
	}

	suspend fun awaitRelease() {
		releaseSignal.await()
	}
}
