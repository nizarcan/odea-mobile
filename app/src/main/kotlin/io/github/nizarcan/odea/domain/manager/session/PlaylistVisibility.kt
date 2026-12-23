/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import io.github.nizarcan.odea.domain.model.DomainUser
import io.github.nizarcan.odea.domain.server.AuthMethod
import io.github.nizarcan.odea.preferences.AccountPreferences

/** Servers return every user's playlists to an admin, so those can be narrowed to the admin's own. */
class PlaylistVisibility(
	private val sessionManager: SessionManager,
	private val accountPreferences: AccountPreferences
) {
	/** The only owner whose playlists are shown, or null when all of them are. */
	val owner: String?
		get() = ownerFor(sessionManager.sessionState.value, accountPreferences.ownPlaylistsOnly)

	val ownerChanges: Flow<String?> = combine(
		sessionManager.sessionState,
		snapshotFlow { accountPreferences.ownPlaylistsOnly },
		::ownerFor
	).distinctUntilChanged()

	fun isConfigurable(state: SessionState): Boolean = adminUser(state) != null

	private fun ownerFor(state: SessionState, ownOnly: Boolean): String? =
		if (ownOnly) adminUser(state)?.username else null

	private fun adminUser(state: SessionState): DomainUser? {
		// Jellyfin does not report playlist owners and Audiobookshelf playlists are unsupported
		val reportsOwners = when (sessionManager.authMethod) {
			AuthMethod.Token, AuthMethod.ApiKey -> true
			AuthMethod.Jellyfin, AuthMethod.Audiobookshelf -> false
		}
		return (state as? SessionState.Authenticated)?.currentUser
			?.takeIf { reportsOwners && it.hasRole("admin") }
	}
}

/** Playlists without a known owner stay visible, like in the database queries. */
fun isOwnedBy(playlistOwner: String?, owner: String?): Boolean =
	owner == null || playlistOwner == null || playlistOwner.equals(owner, ignoreCase = true)
