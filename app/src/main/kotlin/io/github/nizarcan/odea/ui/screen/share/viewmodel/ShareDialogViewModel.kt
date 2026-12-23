/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.share.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.ui.core.UiState
import kotlin.time.Clock
import kotlin.time.Duration

class ShareDialogViewModel(
	private val sessionManager: SessionManager
) : ViewModel() {
	val state: StateFlow<UiState<String?>>
		field = MutableStateFlow<UiState<String?>>(UiState.Success(null))

	fun share(
		id: String,
		expiry: Duration?,
		description: String? = null,
		downloadable: Boolean = false
	) {
		viewModelScope.launch {
			state.value = UiState.Loading()
			try {
				val expiration = expiry?.let { Clock.System.now() + it }
				val url = sessionManager.shares
					?.createShare(
						ids = listOf(id),
						description = description,
						expiresAt = expiration,
						downloadable = downloadable
					)
					?.url
				state.value = UiState.Success(url)
			} catch (e: Exception) {
				state.value = UiState.Error(e)
			}
		}
	}
}
