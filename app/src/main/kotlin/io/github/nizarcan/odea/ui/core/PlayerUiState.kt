/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.core

import kotlinx.serialization.Serializable
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.DomainSongCollection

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
	val positionMs: Long? = null,
	val isLoading: Boolean = false,
	val preservePitch: Boolean = true,
	val playbackSpeed: Float = 1.0f,
	val playbackBitrate: Int? = null,
	val playbackBitDepth: Int? = null,
	val playbackSampleRate: Int? = null,
	val playbackMimeType: String? = null
) {
	/**
	 * Resolves the media item to resume after a queue may have been filtered (e.g. explicit
	 * content). Prefers the index when it still points at [currentSong], otherwise finds the
	 * current song by id, and only falls back to the saved index or the start of the queue.
	 */
	fun resolveResumeIndex(queue: List<QueueSong>): Int {
		if (queue.isEmpty()) return 0
		val currentId = currentSong?.id
		if (currentId != null) {
			if (currentIndex in queue.indices && queue[currentIndex].id == currentId) {
				return currentIndex
			}
			val match = queue.indexOfFirst { it.id == currentId }
			if (match >= 0) return match
			return 0
		}
		return currentIndex.takeIf { it in queue.indices } ?: 0
	}

	/**
	 * Resolves the resume position for [index] in [queue]. Uses the exact [positionMs] when it
	 * belongs to the resumed song, falling back to the legacy [progress] fraction.
	 */
	fun resolveResumePositionMs(queue: List<QueueSong>, index: Int): Long {
		val song = queue.getOrNull(index) ?: return 0L
		val currentId = currentSong?.id
		if (currentId != null && song.id != currentId) return 0L

		val savedPosition = positionMs
		if (savedPosition != null && savedPosition >= 0L &&
			(currentId != null || index == currentIndex)
		) {
			val durationMs = song.duration.inWholeMilliseconds
			return if (durationMs > 0L) savedPosition.coerceIn(0L, durationMs) else savedPosition
		}

		val durationMs = song.duration.inWholeMilliseconds
		return if (durationMs > 0L) {
			(progress.coerceIn(0f, 1f) * durationMs).toLong().coerceAtLeast(0L)
		} else {
			0L
		}
	}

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
