/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.artist.viewmodel

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.database.dao.LetterCount
import io.github.nizarcan.odea.database.mapper.toDomainModel
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.signedInTransitions
import io.github.nizarcan.odea.domain.manager.session.SessionState
import io.github.nizarcan.odea.domain.model.DomainArtist
import io.github.nizarcan.odea.domain.model.DomainArtistListType
import io.github.nizarcan.odea.domain.model.DomainFilter
import io.github.nizarcan.odea.domain.model.toBitmask
import io.github.nizarcan.odea.domain.model.toDomainFilters
import io.github.nizarcan.odea.domain.repository.ArtistRepository
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.ui.viewmodel.SelectableViewModel


class ArtistListViewModel(
	initialListType: DomainArtistListType? = null,
	initialFilters: Set<DomainFilter>? = null,
	private val repository: ArtistRepository,
	private val albumDao: AlbumDao,
	private val sessionManager: SessionManager,
	private val preferenceManager: PreferenceManager
) : SelectableViewModel<DomainArtist>() {

	val listType: StateFlow<DomainArtistListType>
		field = MutableStateFlow(initialListType ?: preferenceManager.artistSortType)

	val selectedFilters: StateFlow<Set<DomainFilter>>
		field = MutableStateFlow(
			initialFilters ?: preferenceManager.artistFilters.toDomainFilters()
		)

	val letterCounts: StateFlow<List<LetterCount>>
		field = MutableStateFlow(emptyList())

	val gridState = LazyGridState()

	private var letterCountsJob: Job? = null

	init {
		launch {
			sessionManager.sessionState.signedInTransitions().collect { refreshArtists(false) }
		}
	}

	fun refreshArtists(fullRefresh: Boolean) = launch {
		items = repository.getArtists(
			fullRefresh,
			listType.value,
			selectedFilters.value
		).cachedIn(viewModelScope)
		letterCountsJob?.cancel()
		letterCountsJob = viewModelScope.launch {
			repository.getArtistLetterCounts(selectedFilters.value).collect {
				letterCounts.value = it
			}
		}
	}

	fun selectArtist(artist: DomainArtist?) {
		selected = artist
	}

	fun clearSelection() = selectArtist(null)

	fun starArtist(isStarred: Boolean) {
		launch {
			val artist = selected ?: return@launch
			if (isStarred) repository.starArtist(artist.id) else repository.unstarArtist(artist.id)
			refreshArtists(false)
		}
	}

	fun addArtistAlbumsToQueue(player: PlayerRepository) {
		val artist = selected ?: return
		viewModelScope.launch {
			val artistAlbums =
				albumDao.getAlbumsByArtist(artist.id).firstOrNull() ?: emptyList()
			artistAlbums.map { it.toDomainModel() }.forEach { album ->
				player.appendQueue(album)
			}
		}
	}

	fun playArtistAlbumsNext(player: PlayerRepository) {
		val artist = selected ?: return
		launch {
			val artistAlbums =
				albumDao.getAlbumsByArtist(artist.id).firstOrNull() ?: emptyList()
			artistAlbums.map { it.toDomainModel() }.forEach { album ->
				player.playNext(album)
			}
		}
	}

	fun setListType(newListType: DomainArtistListType) {
		listType.value = newListType
		preferenceManager.artistSortType = newListType
		refreshArtists(false)
	}

	fun toggleFilter(filter: DomainFilter) {
		val current = selectedFilters.value
		val newFilters = if (current.contains(filter)) {
			current - filter
		} else {
			current + filter
		}
		selectedFilters.value = newFilters
		preferenceManager.artistFilters = newFilters.toBitmask()
		refreshArtists(false)
	}

}
