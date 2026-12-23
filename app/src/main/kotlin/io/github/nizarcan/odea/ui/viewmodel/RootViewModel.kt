/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

class RootViewModel : ViewModel() {
	val events: SharedFlow<Event>
		field = MutableSharedFlow<Event>()

	fun requestScrollToTop() {
		viewModelScope.launch {
			events.emit(Event.ScrollToTop)
		}
	}

	sealed class Event {
		object ScrollToTop : Event()
	}
}
