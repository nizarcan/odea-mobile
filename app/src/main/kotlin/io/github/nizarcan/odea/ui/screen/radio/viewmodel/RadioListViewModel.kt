/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.radio.viewmodel

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.signedInTransitions
import io.github.nizarcan.odea.domain.manager.session.SessionState
import io.github.nizarcan.odea.domain.model.DomainRadio
import io.github.nizarcan.odea.domain.repository.RadioRepository
import io.github.nizarcan.odea.ui.viewmodel.SelectableViewModel

class RadioListViewModel(
	private val repository: RadioRepository,
	private val sessionManager: SessionManager
) : SelectableViewModel<DomainRadio>() {
	val gridState = LazyGridState()

	init {
		viewModelScope.launch {
			sessionManager.sessionState.signedInTransitions().collect { refreshRadios(false) }
		}
	}

	fun refreshRadios(fullRefresh: Boolean) = launch {
		items = repository.getRadios(fullRefresh).cachedIn(viewModelScope)
	}
}
