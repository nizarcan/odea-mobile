/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session

import com.russhwolf.settings.Settings
import com.russhwolf.settings.set
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.manager.session.connectivity.ServerProbe
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.domain.accounts.defaultAccountLabel
import io.github.nizarcan.odea.domain.model.DomainUser
import io.github.nizarcan.odea.domain.server.AuthMethod
import io.github.nizarcan.odea.domain.server.BulkSongServer
import io.github.nizarcan.odea.domain.server.ChatServer
import io.github.nizarcan.odea.domain.server.InvalidCredentialsException
import io.github.nizarcan.odea.domain.server.MusicServer
import io.github.nizarcan.odea.domain.server.MusicServerFactory
import io.github.nizarcan.odea.domain.server.PlaylistCoverServer
import io.github.nizarcan.odea.domain.server.AudiobookServer
import io.github.nizarcan.odea.domain.server.ProgressServer
import io.github.nizarcan.odea.domain.server.RadioServer
import io.github.nizarcan.odea.domain.server.ServerCredentials
import io.github.nizarcan.odea.domain.server.ServerExtension
import io.github.nizarcan.odea.domain.server.ServerInfo
import io.github.nizarcan.odea.domain.server.ShareServer
import io.github.nizarcan.odea.domain.server.audiobookshelf.AudiobookshelfMusicServer
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.util.Logger
import io.github.nizarcan.odea.util.TTLLruCache
import io.github.nizarcan.odea.util.getEncryptedString
import io.github.nizarcan.odea.util.insertEncryptedString
import kotlin.time.Duration.Companion.minutes
import kotlin.time.DurationUnit

sealed interface SessionState {
	data object Unauthenticated : SessionState
	data class Authenticated(
		val currentUser: DomainUser?,
		val serverInfo: ServerInfo?
	) : SessionState
}

data class LoginResult(
	val user: DomainUser,
	val serverInfo: ServerInfo?
)

class SessionManager(
	private val settings: Settings,
	private val preferenceManager: PreferenceManager,
	private val accountStore: AccountStore,
	private val serverFactory: MusicServerFactory,
	accountSession: AccountSession
) : AutoCloseable {
	val ttlLruCache = TTLLruCache<String, String>(
		maxSize = 500,
		defaultTtlMillis = 30.minutes.toLong(DurationUnit.MILLISECONDS)
	)

	private companion object {
		const val TAG = "SessionManager"

		val LegacyCredentialKeys = listOf(
			"instanceUrl",
			"username",
			"authMethod",
			"password",
			"apiKey",
			"jellyfinToken",
			"jellyfinUserId",
			"absAccessToken",
			"absRefreshToken",
			"absUserId"
		)
	}

	/** Fixed for the lifetime of the session; switching accounts opens a new session. */
	private val accountId: String? = accountSession.accountId

	private fun key(name: String, accountId: String? = this.accountId): String =
		accountStore.credentialKey(accountId, name)

	private fun readString(name: String, accountId: String? = this.accountId): String =
		settings.getString(key(name, accountId), "")

	private fun writeString(name: String, value: String, accountId: String? = this.accountId) {
		settings[key(name, accountId)] = value
	}

	private fun readSecret(name: String, accountId: String? = this.accountId): String =
		settings.getEncryptedString(key(name, accountId), "")

	private fun writeSecret(name: String, value: String?, accountId: String? = this.accountId) {
		settings.insertEncryptedString(key(name, accountId), value)
	}

	private fun hasStoredCredentials(accountId: String?): Boolean {
		val instanceUrl = readString("instanceUrl", accountId)
		return instanceUrl.isNotBlank() && when (authMethodFor(accountId)) {
			AuthMethod.Token -> readString("username", accountId).isNotBlank() &&
				readString("password", accountId).isNotBlank()

			AuthMethod.ApiKey -> readString("apiKey", accountId).isNotBlank()
			AuthMethod.Jellyfin -> readString("jellyfinToken", accountId).isNotBlank() &&
				readString("jellyfinUserId", accountId).isNotBlank()

			AuthMethod.Audiobookshelf -> readString("absAccessToken", accountId).isNotBlank() &&
				readString("absRefreshToken", accountId).isNotBlank()
		}
	}

	private val cache = SessionCache(
		readValue = { name -> readString(name) },
		writeValue = { name, value -> writeString(name, value) },
		removeValue = { name -> settings.remove(key(name)) }
	)

	private val cachedUser: DomainUser? = cache.readUser()
	private val cachedServerInfo: ServerInfo? = cache.readServerInfo()
	private val hasInitialCredentials: Boolean = hasStoredCredentials(accountId)

	private val _state = MutableStateFlow(
		initialSessionState(
			hasStoredCredentials = hasInitialCredentials,
			cachedUser = cachedUser,
			cachedServerInfo = cachedServerInfo
		)
	)
	val sessionState: StateFlow<SessionState> = _state.asStateFlow()

	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

	val metadataCache = MetadataCache(scope)

	val serverProbe = ServerProbe()

	val username: String
		get() = readString("username")

	val instanceUrl: String
		get() = readString("instanceUrl")

	val authMethod: AuthMethod
		get() = authMethodFor(accountId)

	private fun authMethodFor(accountId: String?): AuthMethod = runCatching {
		AuthMethod.valueOf(
			settings.getString(key("authMethod", accountId), AuthMethod.Token.name)
		)
	}.getOrDefault(AuthMethod.Token)

	val jellyfinUserId: String
		get() = readString("jellyfinUserId")

	val absUserId: String
		get() = readString("absUserId")

	private fun storedCredentials(accountId: String?): ServerCredentials = when (
		authMethodFor(accountId)
	) {
		AuthMethod.Token -> ServerCredentials.Token(
			username = readString("username", accountId),
			password = readSecret("password", accountId)
		)

		AuthMethod.ApiKey -> ServerCredentials.ApiKey(apiKey = readSecret("apiKey", accountId))

		AuthMethod.Jellyfin -> ServerCredentials.Jellyfin(
			username = readString("username", accountId),
			accessToken = readSecret("jellyfinToken", accountId),
			userId = readString("jellyfinUserId", accountId)
		)

		AuthMethod.Audiobookshelf -> ServerCredentials.Audiobookshelf(
			username = readString("username", accountId),
			accessToken = readSecret("absAccessToken", accountId),
			refreshToken = readSecret("absRefreshToken", accountId),
			userId = readString("absUserId", accountId)
		)
	}

	private val initialCredentials: ServerCredentials = storedCredentials(accountId)

	var api: MusicServer = serverFactory.create(
		baseUrl = instanceUrl,
		credentials = initialCredentials
	).bindTokenRefreshPersistence(accountId)
		private set

	val bulkSongs: BulkSongServer?
		get() = api as? BulkSongServer

	val chat: ChatServer?
		get() = api as? ChatServer

	val shares: ShareServer?
		get() = api as? ShareServer

	val radio: RadioServer?
		get() = api as? RadioServer

	val playlistCovers: PlaylistCoverServer?
		get() = api as? PlaylistCoverServer

	val progress: ProgressServer?
		get() = api as? ProgressServer

	val audiobooks: AudiobookServer?
		get() = api as? AudiobookServer

	init {
		if (hasInitialCredentials) {
			scope.launch {
				try {
					login(instanceUrl, initialCredentials, existingServer = api)
				} catch (e: InvalidCredentialsException) {
					Logger.e(TAG, "Credentials invalid, logging out", e)
					logout()
				} catch (e: Exception) {
					Logger.w(TAG, "Failed to reach server during restoration, treating as offline authenticated", e)
					// keep whatever we cached for the first frame instead of blanking the shell
					_state.value = SessionState.Authenticated(
						currentUser = cachedUser,
						serverInfo = cachedServerInfo
					)
				}
			}
		}
	}

	@Throws(InvalidCredentialsException::class)
	suspend fun login(
		instanceUrl: String,
		username: String,
		password: String,
		accountId: String? = this.accountId
	): LoginResult = login(
		instanceUrl = instanceUrl,
		credentials = ServerCredentials.Token(username = username, password = password),
		accountId = accountId
	)

	@Throws(InvalidCredentialsException::class)
	suspend fun login(
		instanceUrl: String,
		apiKey: String,
		accountId: String? = this.accountId
	): LoginResult = login(
		instanceUrl = instanceUrl,
		credentials = ServerCredentials.ApiKey(apiKey = apiKey),
		accountId = accountId
	)

	suspend fun loginJellyfin(
		instanceUrl: String,
		credentials: ServerCredentials.Jellyfin,
		accountId: String? = this.accountId
	): LoginResult = login(
		instanceUrl = instanceUrl,
		credentials = credentials,
		accountId = accountId
	)

	suspend fun loginAudiobookshelf(
		instanceUrl: String,
		credentials: ServerCredentials.Audiobookshelf,
		accountId: String? = this.accountId
	): LoginResult = login(
		instanceUrl = instanceUrl,
		credentials = credentials,
		accountId = accountId
	)

	private suspend fun login(
		instanceUrl: String,
		credentials: ServerCredentials,
		accountId: String? = this.accountId,
		existingServer: MusicServer? = null
	): LoginResult {
		val server = existingServer.reuseIfMatching(credentials)
			?: serverFactory.create(
				baseUrl = instanceUrl,
				credentials = credentials
			)

		val serverInfo = if (accountId == this.accountId) {
			serverProbe.record { server.serverInfo() }
		} else {
			server.serverInfo()
		}
		Logger.i(TAG, "Ping result: $serverInfo")

		val user = server.currentUser()

		writeString("instanceUrl", instanceUrl, accountId)
		when (credentials) {
			is ServerCredentials.Token -> {
				writeString("authMethod", AuthMethod.Token.name, accountId)
				writeString("username", credentials.username, accountId)
				writeSecret("password", credentials.password, accountId)
				clearOtherCredentials(accountId, AuthMethod.Token)
			}

			is ServerCredentials.ApiKey -> {
				writeString("authMethod", AuthMethod.ApiKey.name, accountId)
				writeString("username", user.username, accountId)
				writeSecret("apiKey", credentials.apiKey, accountId)
				clearOtherCredentials(accountId, AuthMethod.ApiKey)
			}

			is ServerCredentials.Jellyfin -> {
				writeString("authMethod", AuthMethod.Jellyfin.name, accountId)
				writeString("username", credentials.username, accountId)
				writeSecret("jellyfinToken", credentials.accessToken, accountId)
				writeString("jellyfinUserId", credentials.userId, accountId)
				clearOtherCredentials(accountId, AuthMethod.Jellyfin)
			}

			is ServerCredentials.Audiobookshelf -> {
				writeString("authMethod", AuthMethod.Audiobookshelf.name, accountId)
				writeString("username", credentials.username, accountId)
				// the client may have rotated the tokens while validating the session
				val (accessToken, refreshToken) =
					(server as? AudiobookshelfMusicServer)?.currentTokens
						?: (credentials.accessToken to credentials.refreshToken)
				writeSecret("absAccessToken", accessToken, accountId)
				writeSecret("absRefreshToken", refreshToken, accountId)
				writeString("absUserId", credentials.userId, accountId)
				clearOtherCredentials(accountId, AuthMethod.Audiobookshelf)
			}
		}

		// cache the validated identity for the next optimistic restore; logins for a non-active
		// target account must write under that account's prefix, not the current session's
		SessionCache(
			readValue = { name -> readString(name, accountId) },
			writeValue = { name, value -> writeString(name, value, accountId) },
			removeValue = { name -> settings.remove(key(name, accountId)) }
		).write(user = user, serverInfo = serverInfo)

		// keep the account list in sync with what the server reports
		accountStore.account(accountId.orEmpty())
			?.let { account ->
				accountStore.update(
					account.copy(
						username = readString("username", accountId),
						instanceUrl = instanceUrl,
						serverType = serverInfo?.type ?: account.serverType
					)
				)
			}

		if (accountId == this.accountId) {
			api = server.bindTokenRefreshPersistence(accountId)
			_state.value = SessionState.Authenticated(
				currentUser = user,
				serverInfo = serverInfo
			)
		}

		return LoginResult(user = user, serverInfo = serverInfo)
	}

	private fun clearOtherCredentials(accountId: String?, keep: AuthMethod) {
		if (keep != AuthMethod.Token) writeSecret("password", null, accountId)
		if (keep != AuthMethod.ApiKey) writeSecret("apiKey", null, accountId)
		if (keep != AuthMethod.Jellyfin) {
			writeSecret("jellyfinToken", null, accountId)
			writeString("jellyfinUserId", "", accountId)
		}
		if (keep != AuthMethod.Audiobookshelf) {
			writeSecret("absAccessToken", null, accountId)
			writeSecret("absRefreshToken", null, accountId)
			writeString("absUserId", "", accountId)
		}
	}

	fun logout() {
		clearCredentials(accountId)
		markUnauthenticated()
	}

	/** Removes the stored credentials of one account without touching the account list. */
	fun clearCredentials(accountId: String?) {
		if (accountId.isNullOrBlank()) return
		for (name in LegacyCredentialKeys) {
			settings.remove(key(name, accountId))
		}
		settings.remove(key("currentUser", accountId))
		settings.remove(key("serverInfo", accountId))
		if (accountId == this.accountId) {
			ttlLruCache.clear()
			metadataCache.clear()
			serverProbe.reset()
			api = serverFactory.create(
				baseUrl = "",
				credentials = ServerCredentials.Token("", "")
			)
		}
	}

	fun markUnauthenticated() {
		_state.value = SessionState.Unauthenticated
	}

	override fun close() {
		scope.cancel()
		ttlLruCache.clear()
		metadataCache.clear()
	}

	fun refreshClient() {
		metadataCache.clear()
		serverProbe.reset()
		api = serverFactory.create(
			baseUrl = instanceUrl,
			credentials = storedCredentials(accountId)
		).bindTokenRefreshPersistence(accountId)
	}

	/**
	 * Restoring a session continues with the server built for the same credentials at construction
	 * time, which may already have asked what it supports. An Audiobookshelf server owns a rotating
	 * refresh token, so it only matches while it still holds the stored pair.
	 */
	private fun MusicServer?.reuseIfMatching(credentials: ServerCredentials): MusicServer? {
		val absServer = this as? AudiobookshelfMusicServer ?: return this
		val absCredentials = credentials as? ServerCredentials.Audiobookshelf ?: return null
		val (accessToken, refreshToken) = absServer.currentTokens

		return absServer.takeIf {
			accessToken == absCredentials.accessToken && refreshToken == absCredentials.refreshToken
		}
	}

	/**
	 * Audiobookshelf rotates its refresh token on every refresh, so refreshed tokens must be
	 * persisted under the account they belong to.
	 */
	private fun MusicServer.bindTokenRefreshPersistence(accountId: String?): MusicServer {
		(this as? AudiobookshelfMusicServer)?.onTokensRefreshed = { accessToken, refreshToken ->
			writeSecret("absAccessToken", accessToken, accountId)
			writeSecret("absRefreshToken", refreshToken, accountId)
			Logger.i(TAG, "Persisted refreshed Audiobookshelf tokens")
		}
		return this
	}

	fun updateInstanceUrl(url: String) {
		val rawUrl = url.trim().removeSuffix("/")
		val formattedUrl = if (rawUrl.startsWith("https://") || rawUrl.startsWith("http://")) {
			rawUrl
		} else {
			"https://$rawUrl"
		}
		if (formattedUrl.isBlank() || formattedUrl == instanceUrl) return

		val oldDefaultLabel = defaultAccountLabel(instanceUrl)
		writeString("instanceUrl", formattedUrl)
		accountStore.account(accountId.orEmpty())?.let { account ->
			accountStore.update(
				account.copy(
					instanceUrl = formattedUrl,
					label = if (account.label == oldDefaultLabel) {
						defaultAccountLabel(formattedUrl)
					} else {
						account.label
					}
				)
			)
		}
		refreshClient()
	}

	fun getCoverArtUrl(coverArtId: String) = api.getCoverArtUrl(
		coverArtId,
		size = "${preferenceManager.coverArtQuality.value}"
	)

	suspend fun supportsApiKeyAuthentication(instanceUrl: String): Boolean =
		serverFactory.supportsApiKeyAuthentication(instanceUrl)
}

fun DomainUser.hasRole(role: String): Boolean {
	return this.roles.contains(role)
}

fun DomainUser.canShare(): Boolean {
	return this.hasRole("share")
}

fun SessionManager.canUserShare(): Boolean {
	return (sessionState.value as? SessionState.Authenticated)?.currentUser?.canShare() == true
}

fun SessionManager.getUser(): DomainUser? {
	return (sessionState.value as? SessionState.Authenticated)?.currentUser
}

fun SessionManager.getServerInfo(): ServerInfo? {
	return (sessionState.value as? SessionState.Authenticated)?.serverInfo
}

fun SessionManager.isNavidrome(): Boolean {
	return this.getServerInfo()?.type.equals("navidrome", ignoreCase = true)
}

fun SessionManager.isJellyfin(): Boolean {
	return this.getServerInfo()?.type.equals("jellyfin", ignoreCase = true)
}

fun SessionManager.supportsExtension(extension: ServerExtension): Boolean {
	return this.getServerInfo()?.extensions?.contains(extension) == true
}

/**
 * Emits once whenever the session crosses into the authenticated state. The optimistic cached
 * state and the fresh restore result are both authenticated, so collectors that only need the
 * sign-in edge do not run their work twice.
 */
fun Flow<SessionState>.signedInTransitions(): Flow<Unit> = map {
	it is SessionState.Authenticated
}
	.distinctUntilChanged()
	.filter { it }
	.map { }
