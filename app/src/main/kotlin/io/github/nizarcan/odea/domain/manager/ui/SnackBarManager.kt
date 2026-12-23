/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.ui

import android.content.Context
import androidx.annotation.StringRes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.model.snackbars.PlayerEvent
import io.github.nizarcan.odea.util.MiscUtils

class SnackBarManager {
	private val _events = MutableSharedFlow<PlayerEvent>()
	val events: SharedFlow<PlayerEvent> = _events.asSharedFlow()

	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

	fun notify(@StringRes resource: Int, vararg args: Any) {
		scope.launch {
			_events.emit(PlayerEvent(resource, args.toList()))
		}
	}

	fun notifyAddedToQueue() = notify(R.string.notice_added_to_queue)
	fun notifyPlayNext() = notify(R.string.notice_play_next)

	fun notifyWithAction(
		@StringRes resource: Int,
		@StringRes actionLabelRes: Int,
		onAction: (Context) -> Unit,
		vararg args: Any
	) {
		scope.launch {
			_events.emit(
				PlayerEvent(
					resource = resource,
					args = args.toList(),
					actionLabelRes = actionLabelRes,
					onAction = onAction
				)
			)
		}
	}

	fun notifyRestartRequired() {
		notifyWithAction(
			resource = R.string.notice_restart_required,
			actionLabelRes = R.string.action_restart,
			onAction = { context -> MiscUtils.triggerRebirth(context) }
		)
	}
}
