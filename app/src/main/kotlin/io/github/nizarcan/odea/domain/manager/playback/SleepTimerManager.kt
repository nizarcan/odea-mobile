/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.playback.PlayerRepository
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

sealed interface SleepTimerMode {
	data object Disabled : SleepTimerMode
	data class Time(val endTime: Instant) : SleepTimerMode
	data class Songs(val remaining: Int) : SleepTimerMode
	data object EndOfQueue : SleepTimerMode
	data class EndOfChapter(val chapterTitle: String) : SleepTimerMode
}

class SleepTimerManager(
	private val player: PlayerRepository
) : AutoCloseable {
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
	private var job: Job? = null
	private var observerJob: Job? = null
	private var remainingSongs = 0

	private val _mode = MutableStateFlow<SleepTimerMode>(SleepTimerMode.Disabled)
	val mode = _mode.asStateFlow()

	val endTimeStamp: Instant?
		get() = (mode.value as? SleepTimerMode.Time)?.endTime

	val timeLeft: Duration?
		get() = endTimeStamp?.let { it - Clock.System.now() }

	fun startTimer(duration: Duration) {
		stopTimer()
		val endTime = Clock.System.now() + duration
		_mode.value = SleepTimerMode.Time(endTime)

		job = scope.launch {
			delay(duration)
			player.pause()
			stopTimer()
		}
	}

	fun startSongsTimer(count: Int) {
		stopTimer()
		remainingSongs = count
		_mode.value = SleepTimerMode.Songs(count)
		observeSongs()
	}

	fun startEndOfQueueTimer() {
		stopTimer()
		val state = player.uiState.value
		remainingSongs = if (state.activeIndex != -1) {
			state.activeQueue.size - state.activeIndex
		} else {
			0
		}

		if (remainingSongs > 0) {
			_mode.value = SleepTimerMode.EndOfQueue
			observeSongs()
		}
	}

	fun startEndOfChapterTimer() {
		stopTimer()

		val state = player.audiobookState.value
		val chapter = state.currentChapter ?: return
		val startingChapterIndex = state.chapterIndex

		_mode.value = SleepTimerMode.EndOfChapter(chapter.title)

		observerJob = scope.launch {
			player.bookPosition
				.collect { position ->
					val chapterIndex = player.audiobookState.value.chapterIndex
					if (chapterIndex != startingChapterIndex || position >= chapter.end) {
						player.pause()
						stopTimer()
					}
				}
		}
	}

	private fun observeSongs() {
		observerJob?.cancel()
		observerJob = scope.launch {
			player.uiState
				.map { it.currentIndex }
				.distinctUntilChanged()
				.drop(1)
				.collect {
					remainingSongs--
					if (remainingSongs <= 0) {
						player.pause()
						stopTimer()
					} else {
						val currentMode = _mode.value
						if (currentMode is SleepTimerMode.Songs) {
							_mode.value = SleepTimerMode.Songs(remainingSongs)
						}
					}
				}
		}
	}

	fun stopTimer() {
		job?.cancel()
		job = null
		observerJob?.cancel()
		observerJob = null
		remainingSongs = 0
		_mode.value = SleepTimerMode.Disabled
	}

	override fun close() {
		job?.cancel()
		observerJob?.cancel()
		scope.cancel()
	}
}
