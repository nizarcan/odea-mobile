/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model

import androidx.compose.runtime.Immutable
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * Listening progress of an audiobook, expressed in book-level time (i.e. from the start of the
 * first track, not from the start of the current file).
 */
@Immutable
data class DomainBookProgress(
	val albumId: String,
	val currentTime: Duration,
	val duration: Duration,
	val progress: Float,
	val isFinished: Boolean,
	val lastUpdate: Instant
)

/**
 * Device information sent to Audiobookshelf when starting a listening session.
 */
@Immutable
data class ListeningDeviceInfo(
	val clientName: String,
	val clientVersion: String,
	val deviceId: String,
	val manufacturer: String? = null,
	val model: String? = null
)

/**
 * A server side listening session. [currentTime] is the position the server has saved for the book.
 */
@Immutable
data class ListeningSession(
	val id: String,
	val currentTime: Duration,
	val duration: Duration
)
