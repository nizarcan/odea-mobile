/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session.connectivity

import android.net.NetworkCapabilities
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withContext
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.signedInTransitions
import io.github.nizarcan.odea.domain.manager.session.SessionState
import io.github.nizarcan.odea.domain.model.settings.OfflineMode
import kotlin.time.Duration.Companion.milliseconds

sealed interface ConnectivityState {
	data object Offline : ConnectivityState
	data object Checking : ConnectivityState
	data object Online : ConnectivityState
	data class ServerUnreachable(val cause: Throwable?) : ConnectivityState
}

class ReachabilityFlow(
	private val network: ConnectivityManager,
	private val preferenceManager: PreferenceManager,
	private val sessionManager: SessionManager
) : AutoCloseable {
	private sealed interface Trigger {
		data class NetworkSummary(
			val lost: Boolean,
			val validated: Boolean,
			val metered: Boolean
		) : Trigger
		data object SessionReady : Trigger
		data object OfflineModeChanged : Trigger
	}

	private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

	override fun close() {
		scope.cancel()
	}

	suspend fun ping(): Result<Unit> = withContext(Dispatchers.IO) {
		runCatching {
			check(sessionManager.instanceUrl.isNotBlank()) { "No server configured" }
			sessionManager.api.ping()
		}.map { }
	}

	private val networkTriggers: Flow<Trigger> = network.status
		.mapNotNull { status ->
			when (status) {
				is NetworkStatus.NetworkLost -> Trigger.NetworkSummary(
					lost = true,
					validated = false,
					metered = false
				)
				is NetworkStatus.NetworkAvailable -> Trigger.NetworkSummary(
					lost = false,
					validated = true,
					metered = network.isMetered.value
				)
				is NetworkStatus.NetworkCapsChanged -> Trigger.NetworkSummary(
					lost = false,
					validated = status.caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
					metered = status.caps.isMetered()
				)
				is NetworkStatus.LinkPropertiesChanged -> null
				else -> null
			}
		}
		.distinctUntilChanged()

	private val triggers: Flow<Trigger> = merge(
		networkTriggers,
		sessionManager.sessionState.signedInTransitions().map { Trigger.SessionReady },
		snapshotFlow { preferenceManager.offlineMode }.distinctUntilChanged().map { Trigger.OfflineModeChanged }
	)

	@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
	val state: StateFlow<ConnectivityState> = triggers
		.debounce(300.milliseconds)
		.transformLatest { trigger ->
			val mode = preferenceManager.offlineMode
			val offline = mode == OfflineMode.Forced ||
				(mode == OfflineMode.NoWiFi && network.isMetered.value) ||
				(trigger is Trigger.NetworkSummary && trigger.lost)

			if (offline) {
				emit(ConnectivityState.Offline)
			} else {
				emit(ConnectivityState.Checking)
				emit(
					ping().fold(
						onSuccess = { ConnectivityState.Online },
						onFailure = { ConnectivityState.ServerUnreachable(it) },
					)
				)
			}
		}
		.distinctUntilChanged()
		.stateIn(scope, SharingStarted.Eagerly, ConnectivityState.Checking)

	val isMetered: StateFlow<Boolean> = network.isMetered

	val isReachable: StateFlow<Boolean> = state
		.map { it is ConnectivityState.Online || it is ConnectivityState.Checking }
		.distinctUntilChanged()
		.stateIn(scope, SharingStarted.Eagerly, true)
}
