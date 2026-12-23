/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.nizarcan.odea.domain.accounts.Account
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.domain.accounts.AccountSessions
import io.github.nizarcan.odea.domain.accounts.defaultAccountLabel
import io.github.nizarcan.odea.domain.server.AuthMethod
import io.github.nizarcan.odea.domain.server.InvalidCredentialsException
import io.github.nizarcan.odea.domain.server.audiobookshelf.AudiobookshelfMusicServerFactory
import io.github.nizarcan.odea.domain.server.jellyfin.JellyfinMusicServerFactory
import io.github.nizarcan.odea.ui.core.LoginEvent
import io.github.nizarcan.odea.ui.core.LoginField
import io.github.nizarcan.odea.ui.core.LoginFormState
import io.github.nizarcan.odea.ui.util.AddressUtil
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

@OptIn(FlowPreview::class)
class LoginManager(
	private val sessionManager: SessionManager,
	private val accountStore: AccountStore,
	private val accountSessions: AccountSessions,
	private val jellyfinFactory: JellyfinMusicServerFactory,
	private val audiobookshelfFactory: AudiobookshelfMusicServerFactory
) : AutoCloseable {
	val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
	private val mainScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())

	override fun close() {
		scope.cancel()
		mainScope.cancel()
	}

	val instanceState = TextFieldState()
	val usernameState = TextFieldState()
	val passwordState = TextFieldState()

	var authMethod by mutableStateOf(AuthMethod.Token)

	/** True while the account sheet's "Add a server" flow is open. */
	var isAddingAccount by mutableStateOf(false)
		private set

	var supportsApiKeyAuthentication by mutableStateOf(false)
		private set

	fun startAddAccount() {
		isAddingAccount = true
		validationShown.value = false
		instanceState.clearText()
		usernameState.clearText()
		passwordState.clearText()
		authMethod = AuthMethod.Token
	}

	fun cancelAddAccount() {
		isAddingAccount = false
	}

	fun selectAuthMethod(method: AuthMethod) {
		if (authMethod != method) {
			passwordState.clearText()
		}
		authMethod = method
	}

	private val validationShown = MutableStateFlow(false)

	val formState: StateFlow<LoginFormState> = combine(
		snapshotFlow { instanceState.text.isBlank() },
		snapshotFlow { usernameState.text.isBlank() },
		snapshotFlow { passwordState.text.isBlank() },
		snapshotFlow { authMethod },
		validationShown
	) { instanceBlank, usernameBlank, secretBlank, method, shown ->
		LoginFormState(
			instanceError = shown && instanceBlank,
			usernameError = shown && (
				method == AuthMethod.Token ||
					method == AuthMethod.Jellyfin ||
					method == AuthMethod.Audiobookshelf
			) && usernameBlank,
			passwordError = shown && secretBlank
		)
	}.stateIn(
		scope = mainScope,
		started = SharingStarted.WhileSubscribed(5_000),
		initialValue = LoginFormState()
	)

	init {
		mainScope.launch {
			snapshotFlow { instanceState.text.toString() }
				.debounce(800.milliseconds)
				.collectLatest { raw ->
					val supported = raw.isNotBlank() && runCatching {
						sessionManager.supportsApiKeyAuthentication(normalizeUrl(raw))
					}.getOrDefault(false)

					supportsApiKeyAuthentication = supported

					if (!supported && authMethod == AuthMethod.ApiKey) {
						authMethod = AuthMethod.Token
						passwordState.clearText()
					}
				}
		}
	}

	private val _events = MutableSharedFlow<LoginEvent>(extraBufferCapacity = 1)
	val events: SharedFlow<LoginEvent> = _events.asSharedFlow()

	private fun normalizeUrl(url: String): String {
		val trimmed = url.trim().removeSuffix("/")
		return if (trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
			trimmed
		} else {
			"https://$trimmed"
		}
	}

	suspend fun isLocalNetworkInstance(): Boolean {
		val host = AddressUtil.extractHostFromUri(instanceState.text.toString())
			?: return false

		return try {
			withContext(Dispatchers.IO) {
				AddressUtil.isAddressLocal(host)
			}
		} catch (_: Exception) {
			false
		}
	}

	fun login() {
		validationShown.value = true

		val method = authMethod
		val url = instanceState.text.toString().trim().removeSuffix("/")
		val username = usernameState.text.toString()
		val secret = passwordState.text.toString().let {
			if (method == AuthMethod.ApiKey) it.trim() else it
		}

		val invalidField = when {
			url.isBlank() -> LoginField.Instance
			(method == AuthMethod.Token || method == AuthMethod.Jellyfin ||
				method == AuthMethod.Audiobookshelf) && username.isBlank() -> LoginField.Username
			secret.isBlank() -> LoginField.Password
			else -> null
		}

		if (invalidField != null) {
			_events.tryEmit(LoginEvent.ValidationFailed(invalidField))
			return
		}

		val normalizedUrl = normalizeUrl(url)

		// adding an account that is already in the switcher is pointless and would create a second DB
		if (isAddingAccount && accountStore.findDuplicate(normalizedUrl, username) != null) {
			_events.tryEmit(LoginEvent.DuplicateAccount)
			return
		}

		scope.launch {
			// re-authenticating a stale account reuses its id, so its local data is kept
			val targetAccountId = accountStore.findDuplicate(normalizedUrl, username)?.id
				?: UUID.randomUUID().toString()

			val result = try {
				_events.tryEmit(LoginEvent.Loading)
				when (method) {
					AuthMethod.Token -> {
						sessionManager.login(normalizedUrl, username, secret, targetAccountId)
					}

					AuthMethod.ApiKey -> {
						sessionManager.login(normalizedUrl, secret, targetAccountId)
					}

					AuthMethod.Jellyfin -> {
						val creds = jellyfinFactory.authenticate(normalizedUrl, username, secret)
						sessionManager.loginJellyfin(normalizedUrl, creds, targetAccountId)
					}

					AuthMethod.Audiobookshelf -> {
						val creds = audiobookshelfFactory.authenticate(normalizedUrl, username, secret)
						sessionManager.loginAudiobookshelf(normalizedUrl, creds, targetAccountId)
					}
				}
			} catch (_: InvalidCredentialsException) {
				_events.tryEmit(LoginEvent.InvalidCredentials)
				return@launch
			} catch (e: Exception) {
				_events.tryEmit(LoginEvent.Error(e))
				return@launch
			}

			// API key logins only learn the user name after the server answered
			val duplicate = accountStore.findDuplicate(
				instanceUrl = normalizedUrl,
				username = result.user.username,
				excludingId = targetAccountId
			)

			if (duplicate != null) {
				sessionManager.clearCredentials(targetAccountId)
				_events.tryEmit(LoginEvent.DuplicateAccount)
				return@launch
			}

			val existing = accountStore.account(targetAccountId)
			val serverType = result.serverInfo?.type

			val account = if (existing != null) {
				existing.copy(
					authMethodName = method.name,
					instanceUrl = normalizedUrl,
					username = result.user.username,
					serverType = serverType ?: existing.serverType
				)
			} else {
				Account(
					id = targetAccountId,
					authMethodName = method.name,
					instanceUrl = normalizedUrl,
					username = result.user.username,
					label = defaultAccountLabel(normalizedUrl),
					serverType = serverType,
					addedAt = System.currentTimeMillis()
				)
			}

			if (existing == null) {
				accountStore.add(account)
			} else {
				accountStore.update(account)
			}

			val isFirstAccount = accountStore.accounts.size == 1
			if (isFirstAccount) accountStore.adoptPendingPreferences(targetAccountId)

			// fire and forget: this LoginManager lives in the session the switch is about to close
			_events.tryEmit(LoginEvent.Success)
			accountSessions.requestSwitch(targetAccountId)
		}
	}
}
