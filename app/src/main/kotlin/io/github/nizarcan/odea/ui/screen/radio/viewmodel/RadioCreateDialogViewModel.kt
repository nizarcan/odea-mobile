/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.radio.viewmodel

import androidx.compose.foundation.text.input.TextFieldState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.ui.SnackBarManager
import io.github.nizarcan.odea.ui.core.UiState
import io.github.nizarcan.odea.ui.viewmodel.AsyncViewModel

class RadioCreateDialogViewModel(
	private val sessionManager: SessionManager,
	private val snackBarManager: SnackBarManager
) : AsyncViewModel<Nothing?>(UiState.Success(null)) {
	private val _events = Channel<Event>()
	val events = _events.receiveAsFlow()

	val name = TextFieldState()
	val streamUrl = TextFieldState()
	val homepageUrl = TextFieldState()

	fun create() {
		launch {
			setLoading()
			sessionManager.radio?.createRadioStation(
				name = name.text.toString(),
				streamUrl = streamUrl.text.toString(),
				homepageUrl = homepageUrl.text.toString().trim().takeIf { it.isNotBlank() }
			)
			snackBarManager.notify(R.string.notice_created_radio, name.text.toString())
			setSuccess(null)
			_events.send(Event.Dismiss)
		}
	}

	sealed class Event {
		object Dismiss : Event()
	}
}
