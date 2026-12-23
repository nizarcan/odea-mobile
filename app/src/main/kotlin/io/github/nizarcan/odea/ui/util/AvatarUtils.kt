/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import org.koin.compose.koinInject
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.domain.manager.session.SessionManager

/** The picture of a user on the server, or null when the server has none. */
@Composable
fun rememberAvatarRequest(username: String): ImageRequest? {
	val platformContext = LocalPlatformContext.current
	val sessionManager = koinInject<SessionManager>()
	val accountStore = koinInject<AccountStore>()
	val accountSession = koinInject<AccountSession>()

	return remember(username) {
		val url = sessionManager.api.getAvatarUrl(username) ?: return@remember null
		val cacheKey = accountStore.avatarCacheKey(accountSession.accountId, username)
		ImageRequest.Builder(platformContext)
			.data(url)
			.diskCacheKey(cacheKey)
			.memoryCacheKey(cacheKey)
			.build()
	}
}
