/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * A chapter of an audiobook. [start] and [end] are book level positions (from the start of the
 * first track), not positions inside the current file.
 */
@Immutable
@Serializable
data class DomainChapter(
	val id: Int? = null,
	val title: String,
	val start: Duration,
	val end: Duration
) {
	val duration: Duration
		get() = end - start

	fun contains(position: Duration): Boolean = position >= start && position < end
}
