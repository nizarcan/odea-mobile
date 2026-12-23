/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session.connectivity

import android.net.NetworkCapabilities
import android.os.SystemClock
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

/** [network] identifies the default network, it is null while there is none. */
internal data class NetworkSummary(
	val network: Any?,
	val validated: Boolean,
	val metered: Boolean
) {
	/** Whether an answer the server gave on the [previous] network says nothing about this one. */
	fun invalidates(previous: NetworkSummary) =
		network != previous.network || (previous.validated && !validated)
}

class ReachabilityFlow(
	private val network: ConnectivityManager,
	private val preferenceManager: PreferenceManager,
	private val sessionManager: SessionManager
) : AutoCloseable {
	private sealed interface Trigger {
		data class NetworkChanged(val summary: NetworkSummary) : Trigger
		data object SessionReady : Trigger
		data object OfflineModeChanged : Trigger
	}

	private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

	override fun close() {
		scope.cancel()
	}

	@Volatile
	private var networkChangedAt: Long? = null

	private suspend fun checkServer(): Result<Unit> {
		if (sessionManager.instanceUrl.isBlank()) {
			return Result.failure(IllegalStateException("No server configured"))
		}
		return sessionManager.serverProbe.check(scope, networkChangedAt) { sessionManager.api.ping() }
	}

	private val networkTriggers: Flow<Trigger> = network.status
		.mapNotNull { status ->
			when (status) {
				is NetworkStatus.NetworkLost -> NetworkSummary(
					network = null,
					validated = false,
					metered = false
				)
				is NetworkStatus.NetworkAvailable -> NetworkSummary(
					network = status.network,
					validated = true,
					metered = network.isMetered.value
				)
				is NetworkStatus.NetworkCapsChanged -> NetworkSummary(
					network = status.network,
					validated = status.caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
					metered = status.caps.isMetered()
				)
				is NetworkStatus.LinkPropertiesChanged -> null
				else -> null
			}
		}
		.distinctUntilChanged { previous, current ->
			if (current.invalidates(previous)) networkChangedAt = SystemClock.elapsedRealtime()
			current == previous
		}
		.map { Trigger.NetworkChanged(it) }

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
				(trigger is Trigger.NetworkChanged && trigger.summary.network == null)

			if (offline) {
				emit(ConnectivityState.Offline)
			} else {
				emit(ConnectivityState.Checking)
				emit(
					checkServer().fold(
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
