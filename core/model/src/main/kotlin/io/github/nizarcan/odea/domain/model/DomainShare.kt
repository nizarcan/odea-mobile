/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model

import androidx.compose.runtime.Immutable
import kotlin.time.Instant

@Immutable
data class DomainShare(
	val id: String,
	val url: String,
	val description: String?,
	val username: String,
	val createdAt: Instant,
	val expiresAt: Instant?,
	val lastVisited: Instant?,
	val visitCount: Int,
	val items: List<DomainShareItem>
)
