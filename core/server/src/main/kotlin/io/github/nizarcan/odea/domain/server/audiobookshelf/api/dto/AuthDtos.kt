/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
internal data class AbsLoginRequest(
	val username: String,
	val password: String
)

@Serializable
internal data class AbsAuthResponse(
	val user: AbsUser? = null,
	val userDefaultLibraryId: String? = null,
	val serverSettings: AbsServerSettings? = null
)

@Serializable
internal data class AbsUser(
	val id: String? = null,
	val username: String? = null,
	val email: String? = null,
	val type: String? = null,
	val accessToken: String? = null,
	val refreshToken: String? = null,
	val token: String? = null,
	val isActive: Boolean? = null,
	val mediaProgress: List<AbsMediaProgress> = emptyList(),
	val librariesAccessible: JsonElement? = null
)

@Serializable
internal data class AbsServerSettings(
	val version: String? = null,
	val language: String? = null
)

@Serializable
internal data class AbsPingResponse(
	val success: Boolean = false
)

@Serializable
internal data class AbsStatusResponse(
	val app: String? = null,
	val serverVersion: String? = null,
	val isInit: Boolean? = null,
	val language: String? = null
)
