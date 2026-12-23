/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.album.viewmodel

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.database.dao.LetterCount
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.signedInTransitions
import io.github.nizarcan.odea.domain.manager.session.SessionState
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainAlbumListType
import io.github.nizarcan.odea.domain.model.DomainFilter
import io.github.nizarcan.odea.domain.model.toBitmask
import io.github.nizarcan.odea.domain.model.toDomainFilters
import io.github.nizarcan.odea.domain.repository.AlbumRepository
import io.github.nizarcan.odea.ui.viewmodel.SelectableViewModel

class AlbumListViewModel(
	initialListType: DomainAlbumListType? = null,
	initialFilters: Set<DomainFilter>? = null,
	private val repository: AlbumRepository,
	private val sessionManager: SessionManager,
	private val preferenceManager: PreferenceManager
) : SelectableViewModel<DomainAlbum>() {
	val listType: StateFlow<DomainAlbumListType>
		field = MutableStateFlow(initialListType ?: preferenceManager.albumSortType)

	val selectedReversed: StateFlow<Boolean>
		field = MutableStateFlow(preferenceManager.albumSortReversed)

	val selectedFilters: StateFlow<Set<DomainFilter>>
		field = MutableStateFlow(
			initialFilters ?: preferenceManager.albumFilters.toDomainFilters()
		)

	val letterCounts: StateFlow<List<LetterCount>>
		field = MutableStateFlow(emptyList())

	val gridState = LazyGridState()

	private var letterCountsJob: Job? = null

	init {
		launch {
			sessionManager.sessionState.signedInTransitions().collect { refreshAlbums(false) }
		}
	}

	fun refreshAlbums(fullRefresh: Boolean) = launch {
		items = repository.getAlbums(
			fullRefresh, listType.value,
			selectedReversed.value,
			selectedFilters.value
		).cachedIn(viewModelScope)
		letterCountsJob?.cancel()
		if (listType.value == DomainAlbumListType.AlphabeticalByName) {
			letterCountsJob = viewModelScope.launch {
				repository.getAlbumLetterCounts(selectedReversed.value, selectedFilters.value).collect {
					letterCounts.value = it
				}
			}
		} else {
			letterCountsJob = null
			letterCounts.value = emptyList()
		}
	}

	fun starAlbum(isStarred: Boolean) {
		launch {
			val selection = selected ?: return@launch
			if (isStarred) repository.starAlbum(selection.id) else repository.unstarAlbum(selection.id)
			refreshAlbums(false)
		}
	}

	fun setRating(newRating: Int) {
		launch {
			val selection = selected ?: return@launch
			repository.rateAlbum(selection.id, newRating)
			refreshAlbums(false)
		}
	}

	fun setListType(newListType: DomainAlbumListType) {
		listType.value = newListType
		preferenceManager.albumSortType = newListType
		refreshAlbums(false)
	}

	fun setReversed(reversed: Boolean) {
		selectedReversed.value = reversed
		preferenceManager.albumSortReversed = reversed
		refreshAlbums(false)
	}

	fun toggleFilter(filter: DomainFilter) {
		val current = selectedFilters.value
		val newFilters = if (current.contains(filter)) {
			current - filter
		} else {
			current + filter
		}
		selectedFilters.value = newFilters
		preferenceManager.albumFilters = newFilters.toBitmask()
		refreshAlbums(false)
	}
}
