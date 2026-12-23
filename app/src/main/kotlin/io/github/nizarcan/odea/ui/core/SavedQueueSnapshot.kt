/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.core

import androidx.compose.runtime.Immutable
import io.github.nizarcan.odea.domain.model.DomainSong

@Immutable
data class SavedQueueSnapshot(
	val songs: List<QueueSong>,
	val activeIndex: Int,
	val progress: Float,
	val isPaused: Boolean,
	val shuffleOrder: List<Int>,
	val isShuffleEnabled: Boolean,
	val currentSong: DomainSong?
)
