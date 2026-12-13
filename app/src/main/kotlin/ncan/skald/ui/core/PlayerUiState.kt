/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.ui.core

import kotlinx.serialization.Serializable
import ncan.skald.domain.model.DomainSong
import ncan.skald.domain.model.DomainSongCollection

@Serializable
data class PlayerUiState(
	val queue: List<QueueSong> = emptyList(),
	val currentSong: DomainSong? = null,
	val currentCollection: DomainSongCollection? = null,
	val currentIndex: Int = -1,
	val isPaused: Boolean = false,
	val isShuffleEnabled: Boolean = false,
	val shuffleOrder: List<Int> = emptyList(),
	val repeatMode: Int = 0,
	val progress: Float = 0f,
	val isLoading: Boolean = false,
	val preservePitch: Boolean = true,
	val playbackSpeed: Float = 1.0f,
	val playbackBitrate: Int? = null,
	val playbackBitDepth: Int? = null,
	val playbackSampleRate: Int? = null,
	val playbackMimeType: String? = null
) {
	val isShuffled: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) {
		isShuffleEnabled && shuffleOrder.size == queue.size &&
			shuffleOrder.isNotEmpty() && shuffleOrder.toSet().size == queue.size &&
			shuffleOrder.all { it in queue.indices }
	}

	val activeQueue: List<QueueSong> by lazy(LazyThreadSafetyMode.PUBLICATION) {
		if (isShuffled) shuffleOrder.map(queue::get) else queue
	}

	val activeIndex: Int by lazy(LazyThreadSafetyMode.PUBLICATION) {
		if (!isShuffled) currentIndex
		else shuffleOrder.indexOf(currentIndex).takeIf { it >= 0 } ?: currentIndex
	}

	fun normalIndex(index: Int): Int =
		if (isShuffled) shuffleOrder.getOrElse(index) { index } else index
}
