/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import io.github.nizarcan.odea.di.LocalAccountSession
import io.github.nizarcan.odea.domain.accounts.AccountSessions
import org.koin.compose.koinInject
import org.koin.compose.scope.UnboundKoinScope

/**
 * Binds the whole app tree to the active account session. A switch cross fades the old tree out
 * and the new one in; the old scope is closed when its tree leaves composition.
 */
@Composable
fun AccountRoot() {
	val sessions = koinInject<AccountSessions>()
	val session by sessions.current.collectAsStateWithLifecycle()

	AnimatedContent(
		targetState = session,
		contentKey = { it.key },
		transitionSpec = {
			// short fade-through: the old tree gets out of the way before the new one appears
			fadeIn(tween(durationMillis = 150, delayMillis = 60)) togetherWith
				fadeOut(tween(durationMillis = 60))
		},
		label = "account"
	) { active ->
		UnboundKoinScope(active.scope) {
			CompositionLocalProvider(
				LocalViewModelStoreOwner provides (active as ViewModelStoreOwner),
				LocalAccountSession provides active
			) {
				App()
			}
		}
		DisposableEffect(active) {
			onDispose { sessions.release(active) }
		}
	}
}
