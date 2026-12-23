/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model

import androidx.compose.runtime.Immutable
import kotlin.time.Instant

@Immutable
data class DomainChatMessage(
	val username: String,
	val time: Instant,
	val message: String
)
