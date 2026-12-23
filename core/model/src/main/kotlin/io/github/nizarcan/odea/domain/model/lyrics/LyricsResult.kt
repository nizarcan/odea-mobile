/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model.lyrics

import androidx.compose.runtime.Immutable

@Immutable
data class LyricsResult(
	val lines: List<LyricsLine>,
	val providerName: String,
	val rawContent: String? = null
) {
	val isSynced: Boolean = lines.any { it.time != null }
}
