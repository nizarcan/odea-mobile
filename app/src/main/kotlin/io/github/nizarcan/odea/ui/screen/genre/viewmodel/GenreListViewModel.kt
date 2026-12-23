/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.genre.viewmodel

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.signedInTransitions
import io.github.nizarcan.odea.domain.manager.session.SessionState
import io.github.nizarcan.odea.domain.model.DomainGenre
import io.github.nizarcan.odea.domain.repository.GenreRepository
import io.github.nizarcan.odea.ui.viewmodel.AsyncViewModel

class GenreListViewModel(
	private val repository: GenreRepository,
	private val sessionManager: SessionManager
) : AsyncViewModel<Flow<PagingData<DomainGenre>>>() {

	val gridState = LazyGridState()

	init {
		viewModelScope.launch {
			sessionManager.sessionState.signedInTransitions().collect { refreshGenres(false) }
		}
	}

	fun refreshGenres(fullRefresh: Boolean) {
		execute {
			repository.getGenres(fullRefresh).cachedIn(viewModelScope)
		}
	}
}
