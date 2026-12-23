/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import io.github.nizarcan.odea.domain.server.InvalidCredentialsException
import io.github.nizarcan.odea.domain.server.ServerCredentials
import io.github.nizarcan.odea.domain.server.ServerException
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsAuthResponse
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsAuthor
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsAuthorsResponse
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsFilterDataResponse
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsItemsPage
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsLibrariesResponse
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsLibrary
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsLibraryItem
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsLoginRequest
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsMediaProgress
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsPlaySessionRequest
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsPlaySessionResponse
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsProgressUpdateRequest
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsShelf
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsSeriesPage
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsPingResponse
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsSearchResponse
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsSessionCloseRequest
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsSessionSyncRequest
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsStatusResponse
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsUser
import kotlin.time.Clock

/**
 * Thin Ktor client for the Audiobookshelf HTTP API.
 *
 * Handles authentication (login, proactive and reactive access-token refresh) so callers can simply
 * issue authenticated requests. Access tokens are short lived (1 hour) while refresh tokens rotate
 * on every refresh, hence [onTokensRefreshed] is invoked with the new pair so the app can persist it.
 */
internal class AudiobookshelfClient(
	baseUrl: String,
	engine: HttpClientEngine,
	accessToken: String = "",
	refreshToken: String = "",
	private val onTokensRefreshed: ((String, String) -> Unit)? = null
) {
	private val baseUrl = baseUrl.trimEnd('/')
	private val json = Json {
		ignoreUnknownKeys = true
	}

	private val client = HttpClient(engine) {
		install(ContentNegotiation) {
			json(json)
		}
	}

	private val refreshMutex = Mutex()

	@Volatile
	private var accessToken: String = accessToken

	@Volatile
	private var accessTokenExpiresAtMs: Long? = tokenExpiryMillis(accessToken)

	@Volatile
	private var refreshToken: String = refreshToken

	/**
	 * The currently held token pair, which may differ from the constructor arguments after a refresh.
	 */
	fun tokens(): Pair<String, String> = accessToken to refreshToken

	suspend fun login(username: String, password: String): ServerCredentials.Audiobookshelf {
		val response = try {
			client.post("$baseUrl/login") {
				contentType(ContentType.Application.Json)
				header(HEADER_RETURN_TOKENS, "true")
				setBody(AbsLoginRequest(username = username, password = password))
			}
		} catch (e: Exception) {
			if (e is InvalidCredentialsException || e is ServerException) throw e
			throw ServerException("Failed to reach the Audiobookshelf server", e)
		}

		if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
			throw InvalidCredentialsException("Invalid Audiobookshelf username or password")
		}
		if (response.status == HttpStatusCode.TooManyRequests) {
			val retryAfter = response.headers[HttpHeaders.RetryAfter]?.toLongOrNull()
			throw ServerException(
				if (retryAfter != null) {
					"Too many login attempts. Try again in $retryAfter seconds."
				} else {
					"Too many login attempts. Try again later."
				}
			)
		}
		if (!response.status.isSuccess()) {
			throw ServerException("Audiobookshelf server returned HTTP ${response.status.value}")
		}

		val body = json.decodeFromString<AbsAuthResponse>(response.bodyAsText())
		val user = body.user ?: throw InvalidCredentialsException("No user returned by Audiobookshelf")
		val newAccessToken = user.accessToken?.takeIf { it.isNotBlank() }
			?: throw InvalidCredentialsException("No access token returned by Audiobookshelf")
		val newRefreshToken = user.refreshToken?.takeIf { it.isNotBlank() }
			?: throw InvalidCredentialsException("No refresh token returned by Audiobookshelf")

		accessToken = newAccessToken
		accessTokenExpiresAtMs = tokenExpiryMillis(newAccessToken)
		refreshToken = newRefreshToken

		return ServerCredentials.Audiobookshelf(
			username = user.username?.takeIf { it.isNotBlank() } ?: username,
			accessToken = newAccessToken,
			refreshToken = newRefreshToken,
			userId = user.id.orEmpty()
		)
	}

	suspend fun ping(): Boolean {
		val response = client.request("$baseUrl/ping") { method = HttpMethod.Get }
		if (!response.status.isSuccess()) {
			throw ServerException("Audiobookshelf ping failed with HTTP ${response.status.value}")
		}
		return runCatching {
			json.decodeFromString<AbsPingResponse>(response.bodyAsText()).success
		}.getOrDefault(true)
	}

	suspend fun status(): AbsStatusResponse =
		getJson("/status") { json.decodeFromString<AbsStatusResponse>(it) }

	suspend fun me(): AbsUser =
		getJson("/api/me") { json.decodeFromString<AbsUser>(it) }

	suspend fun libraries(): List<AbsLibrary> =
		getJson("/api/libraries") { json.decodeFromString<AbsLibrariesResponse>(it).libraries }

	/**
	 * @param filter an already encoded Audiobookshelf filter, e.g. `genres.<base64>` or
	 * `progress.<base64>`.
	 */
	suspend fun items(
		libraryId: String,
		sort: String,
		desc: Boolean,
		page: Int,
		limit: Int,
		filter: String? = null
	): AbsItemsPage = getJson(
		path = "/api/libraries/$libraryId/items",
		params = buildMap {
			put("sort", sort)
			put("desc", if (desc) "1" else "0")
			put("page", page.toString())
			put("limit", limit.toString())
			filter?.let { put("filter", it) }
		}
	) { json.decodeFromString<AbsItemsPage>(it) }

	suspend fun item(itemId: String): AbsLibraryItem =
		getJson(path = "/api/items/$itemId", params = mapOf("expanded" to "1")) {
			json.decodeFromString<AbsLibraryItem>(it)
		}

	suspend fun authors(libraryId: String): List<AbsAuthor> =
		getJson("/api/libraries/$libraryId/authors") {
			json.decodeFromString<AbsAuthorsResponse>(it).authors
		}

	suspend fun author(authorId: String): AbsAuthor =
		getJson(path = "/api/authors/$authorId", params = mapOf("include" to "items")) {
			json.decodeFromString<AbsAuthor>(it)
		}

	suspend fun filterData(libraryId: String): AbsFilterDataResponse =
		getJson("/api/libraries/$libraryId/filterdata") {
			json.decodeFromString<AbsFilterDataResponse>(it)
		}

	suspend fun series(
		libraryId: String,
		page: Int,
		limit: Int = 100
	): AbsSeriesPage = getJson(
		path = "/api/libraries/$libraryId/series",
		params = mapOf("page" to page.toString(), "limit" to limit.toString())
	) { json.decodeFromString<AbsSeriesPage>(it) }

	suspend fun personalized(libraryId: String, limit: Int = 10): List<AbsShelf> = getJson(
		path = "/api/libraries/$libraryId/personalized",
		params = mapOf("limit" to limit.toString())
	) { json.decodeFromString<List<AbsShelf>>(it) }

	suspend fun search(libraryId: String, query: String, limit: Int = 25): AbsSearchResponse =
		getJson(
			path = "/api/libraries/$libraryId/search",
			params = mapOf("q" to query, "limit" to limit.toString())
		) { json.decodeFromString<AbsSearchResponse>(it) }

	suspend fun getBytes(path: String, params: Map<String, String> = emptyMap()): ByteArray {
		val response = authorizedRequest {
			method = HttpMethod.Get
			url("$baseUrl$path")
			params.forEach { (key, value) -> parameter(key, value) }
		}
		return response.bodyAsBytes()
	}

	/** Returns `null` when the book has no progress entry (404). */
	suspend fun mediaProgress(itemId: String): AbsMediaProgress? =
		getJsonOrNull("/api/me/progress/$itemId") { json.decodeFromString<AbsMediaProgress>(it) }

	suspend fun allProgress(): List<AbsMediaProgress> = me().mediaProgress

	suspend fun updateProgress(itemId: String, request: AbsProgressUpdateRequest) {
		authorizedRequest {
			method = HttpMethod.Patch
			url("$baseUrl/api/me/progress/$itemId")
			contentType(ContentType.Application.Json)
			setBody(request)
		}
	}

	suspend fun startPlaySession(
		itemId: String,
		request: AbsPlaySessionRequest
	): AbsPlaySessionResponse {
		val response = authorizedRequest {
			method = HttpMethod.Post
			url("$baseUrl/api/items/$itemId/play")
			contentType(ContentType.Application.Json)
			setBody(request)
		}
		return json.decodeFromString<AbsPlaySessionResponse>(response.bodyAsText())
	}

	suspend fun syncPlaySession(sessionId: String, request: AbsSessionSyncRequest) {
		authorizedRequest {
			method = HttpMethod.Post
			url("$baseUrl/api/session/$sessionId/sync")
			contentType(ContentType.Application.Json)
			setBody(request)
		}
	}

	suspend fun closePlaySession(sessionId: String, request: AbsSessionCloseRequest) {
		authorizedRequest {
			method = HttpMethod.Post
			url("$baseUrl/api/session/$sessionId/close")
			contentType(ContentType.Application.Json)
			setBody(request)
		}
	}

	suspend fun deleteProgress(progressId: String) {
		authorizedRequest {
			method = HttpMethod.Delete
			url("$baseUrl/api/me/progress/$progressId")
		}
	}

	/**
	 * Returns an access token that is guaranteed to be valid for at least
	 * [TOKEN_REFRESH_THRESHOLD_MS], refreshing it if necessary.
	 */
	suspend fun freshAccessToken(): String {
		val token = accessToken
		if (token.isNotBlank() && !isExpiringSoon()) return token

		return refreshMutex.withLock {
			val current = accessToken
			if (current.isNotBlank() && !isExpiringSoon()) current else refreshLocked()
		}
	}

	/**
	 * Forces a refresh regardless of the current token expiry. Used for tests and as a fallback.
	 */
	suspend fun forceRefresh(): String = refreshMutex.withLock { refreshLocked() }

	private suspend fun authorizedRequest(
		allowNotFound: Boolean = false,
		builder: HttpRequestBuilder.() -> Unit
	): HttpResponse {
		val usedToken = freshAccessToken()
		var response = send(usedToken, builder)

		if (response.status == HttpStatusCode.Unauthorized) {
			val refreshedToken = refreshMutex.withLock {
				// another coroutine may have already refreshed while this one was in flight
				val current = accessToken
				if (current != usedToken && current.isNotBlank()) current else refreshLocked()
			}

			response = send(refreshedToken, builder)

			if (response.status == HttpStatusCode.Unauthorized) {
				throw InvalidCredentialsException("Audiobookshelf rejected the access token")
			}
		}

		if (!response.status.isSuccess() &&
			!(allowNotFound && response.status == HttpStatusCode.NotFound)
		) {
			throw ServerException("Audiobookshelf request failed with HTTP ${response.status.value}")
		}

		return response
	}

	private suspend fun send(
		token: String,
		builder: HttpRequestBuilder.() -> Unit
	): HttpResponse = client.request {
		header("Authorization", "Bearer $token")
		builder()
	}

	/**
	 * Must be called while holding [refreshMutex].
	 */
	private suspend fun refreshLocked(): String {
		val currentRefreshToken = refreshToken
		if (currentRefreshToken.isBlank()) {
			throw InvalidCredentialsException("No Audiobookshelf refresh token available")
		}

		val response = try {
			client.post("$baseUrl/auth/refresh") {
				header(HEADER_REFRESH_TOKEN, currentRefreshToken)
			}
		} catch (e: Exception) {
			throw ServerException("Failed to refresh the Audiobookshelf session", e)
		}

		if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
			throw InvalidCredentialsException("Audiobookshelf refresh token is no longer valid")
		}
		if (!response.status.isSuccess()) {
			throw ServerException("Audiobookshelf token refresh failed with HTTP ${response.status.value}")
		}

		val body = json.decodeFromString<AbsAuthResponse>(response.bodyAsText())
		val user = body.user
			?: throw ServerException("Audiobookshelf token refresh returned no user")
		val newAccessToken = user.accessToken?.takeIf { it.isNotBlank() }
			?: throw ServerException("Audiobookshelf token refresh returned no access token")
		// the refresh token rotates, keep the previous one only if the server didn't send a new one
		val newRefreshToken = user.refreshToken?.takeIf { it.isNotBlank() } ?: currentRefreshToken

		accessToken = newAccessToken
		accessTokenExpiresAtMs = tokenExpiryMillis(newAccessToken)
		refreshToken = newRefreshToken
		onTokensRefreshed?.invoke(newAccessToken, newRefreshToken)

		return newAccessToken
	}

	private suspend fun <T> getJson(
		path: String,
		params: Map<String, String> = emptyMap(),
		decode: (String) -> T
	): T {
		val response = authorizedRequest {
			method = HttpMethod.Get
			url("$baseUrl$path")
			params.forEach { (key, value) -> parameter(key, value) }
		}
		return decode(response.bodyAsText())
	}

	private suspend fun <T> getJsonOrNull(
		path: String,
		params: Map<String, String> = emptyMap(),
		decode: (String) -> T
	): T? {
		val response = authorizedRequest(allowNotFound = true) {
			method = HttpMethod.Get
			url("$baseUrl$path")
			params.forEach { (key, value) -> parameter(key, value) }
		}
		if (response.status == HttpStatusCode.NotFound) return null
		return decode(response.bodyAsText())
	}

	private fun isExpiringSoon(): Boolean {
		val expiresAt = accessTokenExpiresAtMs ?: return false
		return expiresAt - Clock.System.now().toEpochMilliseconds() < TOKEN_REFRESH_THRESHOLD_MS
	}

	companion object {
		const val HEADER_RETURN_TOKENS = "x-return-tokens"
		const val HEADER_REFRESH_TOKEN = "x-refresh-token"

		private const val TOKEN_REFRESH_THRESHOLD_MS = 5 * 60 * 1000L

		/**
		 * Decodes the `exp` claim (seconds since epoch) from a JWT without verifying its signature.
		 */
		internal fun tokenExpiryMillis(token: String): Long? {
			val payload = token.split('.').getOrNull(1) ?: return null
			return runCatching {
				val decoded = AbsBase64.decodeUrl(payload).decodeToString()
				Json.parseToJsonElement(decoded)
					.jsonObject["exp"]
					?.jsonPrimitive
					?.longOrNull
					?.times(1000L)
			}.getOrNull()
		}
	}
}
