/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import io.github.nizarcan.odea.domain.manager.runtime.StorageManager
import io.github.nizarcan.odea.domain.repository.PlayerStateRepository
import io.github.nizarcan.odea.util.Logger

/**
 * Orchestrates the two operations that span most of the app: switching the active account and
 * removing an account (credentials, database, files, player state).
 *
 * Switching is in process: [AccountSessions] quiesces the old scope, opens the new one and lets the
 * UI cross fade. Everything account specific is resolved from the current [AccountSession]'s scope;
 * this class itself is global.
 */
class AccountManager(
	private val context: Context,
	private val accountStore: AccountStore,
	private val accountSessions: AccountSessions
) {
	private companion object {
		const val TAG = "AccountManager"
	}

	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

	fun switchTo(accountId: String) {
		accountSessions.requestSwitch(accountId)
	}

	fun removeAccount(account: Account) {
		scope.launch {
			val wasActive = account.id == accountSessions.current.value.accountId

			if (wasActive) {
				accountSessions.switchTo(accountStore.nextActiveAccount(account.id)?.id)
			}

			// a database file may only be deleted once its scope (and Room) are closed
			withTimeoutOrNull(8_000) { accountSessions.awaitReleased(account.id) }

			accountStore.remove(account.id)
			accountStore.removeAccountKeys(account.id)

			val session = accountSessions.current.value
			runCatching { session.scope.get<PlayerStateRepository>().clear(account.id) }
				.onFailure { Logger.e(TAG, "Could not clear player state", it) }
			runCatching { session.scope.get<StorageManager>().deleteAccountStorage(account.id) }
				.onFailure { Logger.e(TAG, "Could not delete account storage", it) }

			val databaseName = AccountFiles.databaseName(account.id)
			context.deleteDatabase(databaseName)
			java.io.File(context.getDatabasePath(databaseName).path + ".lck").delete()

			Logger.i(TAG, "Removed account ${account.id}")
		}
	}

	fun rename(accountId: String, label: String) {
		if (label.isBlank()) return
		accountStore.rename(accountId, label)
	}
}
