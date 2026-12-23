/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.radio.viewmodel

import androidx.compose.foundation.text.input.TextFieldState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.model.DomainRadio
import io.github.nizarcan.odea.ui.core.UiState
import io.github.nizarcan.odea.ui.viewmodel.AsyncViewModel

class RadioUpdateDialogViewModel(
	private val initialRadio: DomainRadio,
	private val sessionManager: SessionManager
) : AsyncViewModel<Nothing?>(UiState.Success(null)) {
	private val _events = Channel<Event>()
	val events = _events.receiveAsFlow()

	val name = TextFieldState(initialRadio.name)
	val streamUrl = TextFieldState(initialRadio.streamUrl)
	val homepageUrl = TextFieldState(initialRadio.homepageUrl.orEmpty())

	fun update() {
		launch {
			setLoading()
			sessionManager.radio?.updateRadioStation(
				id = initialRadio.id,
				streamUrl = streamUrl.text.toString(),
				name = name.text.toString(),
				homepageUrl = homepageUrl.text.toString().takeIf { it.isNotBlank() }
			)
			setSuccess(null)
			_events.send(Event.Dismiss)
		}
	}

	sealed class Event {
		object Dismiss : Event()
	}
}
