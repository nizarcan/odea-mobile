/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.work

import androidx.work.Data
import io.github.nizarcan.odea.domain.accounts.AccountSessions

/**
 * Work runs against the account that enqueued it. A job for a different account is skipped; work
 * enqueued before accounts existed (no id) keeps running against the current session.
 */
fun Data.isForCurrentAccount(sessions: AccountSessions): Boolean {
	val accountId = getString(WorkKeys.ACCOUNT_ID) ?: return true
	return accountId == sessions.current.value.accountId.orEmpty()
}
