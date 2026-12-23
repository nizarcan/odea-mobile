/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model.lyrics

import kotlin.time.Duration

data class LyricsWord(
	val time: Duration,
	val duration: Duration,
	val text: String
)
