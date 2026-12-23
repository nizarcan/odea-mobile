/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class DomainReplayGain(
	val albumGain: Float?,
	val albumPeak: Float?,
	val trackGain: Float?,
	val trackPeak: Float?,
	val baseGain: Float?,
	val fallbackGain: Float?
)
