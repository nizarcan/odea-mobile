/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.playlist.viewmodel

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.manager.session.PlaylistVisibility
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.signedInTransitions
import io.github.nizarcan.odea.domain.manager.session.SessionState
import io.github.nizarcan.odea.domain.model.DomainFilter
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.domain.model.DomainPlaylistListType
import io.github.nizarcan.odea.domain.model.toBitmask
import io.github.nizarcan.odea.domain.model.toDomainFilters
import io.github.nizarcan.odea.domain.repository.PlaylistRepository
import io.github.nizarcan.odea.ui.viewmodel.SelectableViewModel


class PlaylistListViewModel(
	private val repository: PlaylistRepository,
	private val sessionManager: SessionManager,
	private val preferenceManager: PreferenceManager,
	private val playlistVisibility: PlaylistVisibility
) : SelectableViewModel<DomainPlaylist>() {

	val selectedSorting: StateFlow<DomainPlaylistListType>
		field = MutableStateFlow(preferenceManager.playlistSortType)

	val selectedReversed: StateFlow<Boolean>
		field = MutableStateFlow(preferenceManager.playlistSortReversed)

	val selectedFilters: StateFlow<Set<DomainFilter>>
		field = MutableStateFlow(preferenceManager.playlistFilters.toDomainFilters())

	val gridState = LazyGridState()

	init {
		viewModelScope.launch {
			combine(
				sessionManager.sessionState.signedInTransitions(),
				playlistVisibility.ownerChanges
			) { _, _ -> }.collect { refreshPlaylists(false) }
		}
	}

	fun refreshPlaylists(fullRefresh: Boolean) = launch {
		items = repository.getPlaylists(
			fullRefresh,
			selectedSorting.value,
			selectedReversed.value,
			selectedFilters.value
		).cachedIn(viewModelScope)
	}

	fun setSorting(sorting: DomainPlaylistListType) {
		selectedSorting.value = sorting
		preferenceManager.playlistSortType = sorting
		refreshPlaylists(false)
	}

	fun setReversed(reversed: Boolean) {
		selectedReversed.value = reversed
		preferenceManager.playlistSortReversed = reversed
		refreshPlaylists(false)
	}

	fun toggleFilter(filter: DomainFilter) {
		val current = selectedFilters.value
		val newFilters = if (current.contains(filter)) {
			current - filter
		} else {
			current + filter
		}
		selectedFilters.value = newFilters
		preferenceManager.playlistFilters = newFilters.toBitmask()
		refreshPlaylists(false)
	}

}
