/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.share.viewmodel

import androidx.compose.foundation.lazy.grid.LazyGridState
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.signedInTransitions
import io.github.nizarcan.odea.domain.model.DomainShare
import io.github.nizarcan.odea.domain.repository.ShareRepository
import io.github.nizarcan.odea.ui.viewmodel.SelectableListViewModel

class ShareListViewModel(
	private val repository: ShareRepository,
	private val sessionManager: SessionManager
) : SelectableListViewModel<DomainShare>() {
	val gridState = LazyGridState()

	init {
		launch {
			sessionManager.sessionState.signedInTransitions().collect {
				refreshShares()
			}
		}
	}

	fun refreshShares() {
		launch {
			items = repository.getShares()
		}
	}
}
