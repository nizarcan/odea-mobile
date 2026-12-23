/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.core

sealed class SyncUiState {
	object Idle : SyncUiState()
	data class Syncing(val progress: Float, val message: Int) : SyncUiState()
	data class Error(val error: Exception) : SyncUiState()
}

data class LoginFormState(
	val instanceError: Boolean = false,
	val usernameError: Boolean = false,
	val passwordError: Boolean = false
)

enum class LoginField {
	Instance,
	Username,
	Password
}

sealed class LoginEvent {
	object Loading: LoginEvent()
	object Success : LoginEvent()
	object InvalidCredentials : LoginEvent()
	object DuplicateAccount : LoginEvent()
	data class ValidationFailed(val field: LoginField) : LoginEvent()
	data class Error(val error: Exception) : LoginEvent()
}
