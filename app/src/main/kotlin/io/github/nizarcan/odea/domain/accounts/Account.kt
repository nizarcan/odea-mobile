/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

import kotlinx.serialization.Serializable
import io.github.nizarcan.odea.domain.server.AuthMethod

/**
 * A server connection the user has added. Only one account is active at a time; every account owns
 * a Koin scope, and switching builds a new scope in process while the old UI tree fades out.
 */
@Serializable
data class Account(
	val id: String,
	val authMethodName: String,
	val instanceUrl: String,
	val username: String,
	val label: String,
	val serverType: String? = null,
	val addedAt: Long = 0L
) {
	val authMethod: AuthMethod
		get() = runCatching { AuthMethod.valueOf(authMethodName) }.getOrDefault(AuthMethod.Token)

	val isAudiobook: Boolean
		get() = authMethod == AuthMethod.Audiobookshelf

	val host: String
		get() = serverHost(instanceUrl)

	val typeLabel: ServerTypeLabel
		get() = ServerTypeLabel.of(authMethod, serverType)
}

enum class ServerTypeLabel {
	Audiobookshelf,
	Navidrome,
	Subsonic,
	Jellyfin;

	companion object {
		fun of(authMethod: AuthMethod, serverType: String?): ServerTypeLabel {
			if (authMethod == AuthMethod.Audiobookshelf) return Audiobookshelf
			if (authMethod == AuthMethod.Jellyfin) return Jellyfin

			return when (serverType?.lowercase()) {
				"navidrome" -> Navidrome
				null, "" -> Subsonic
				else -> when {
					"navidrome" in serverType.lowercase() -> Navidrome
					else -> Subsonic
				}
			}
		}
	}
}

/** `music.example.com` from `https://music.example.com/` (port kept when non default). */
fun serverHost(rawUrl: String): String {
	val trimmed = rawUrl.trim()
	if (trimmed.isEmpty()) return ""

	val withoutScheme = trimmed.substringAfter("://", trimmed)
	val authority = withoutScheme.substringBefore('/').substringAfterLast('@')
	if (authority.startsWith("[")) {
		// IPv6 literal, keep the brackets
		return authority.substringBefore(']') + "]"
	}

	val host = authority.substringBefore(':')
	val port = authority.substringAfter(':', "")
	return when {
		host.isEmpty() -> authority
		port.isEmpty() || port == "443" || port == "80" -> host
		else -> "$host:$port"
	}
}

fun defaultAccountLabel(instanceUrl: String): String =
	serverHost(instanceUrl).ifBlank { instanceUrl }
