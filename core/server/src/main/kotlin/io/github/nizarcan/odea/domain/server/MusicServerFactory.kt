/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server

fun interface MusicServerFactory {
	fun create(baseUrl: String, credentials: ServerCredentials): MusicServer

	suspend fun supportsApiKeyAuthentication(baseUrl: String): Boolean = false
}
