/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.nowPlaying.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.domain.repository.SongRepository
import io.github.nizarcan.odea.playback.PlayerRepository

class NowPlayingViewModel(
    private val player: PlayerRepository,
    private val songRepository: SongRepository
) : ViewModel() {
	val songIsStarred: StateFlow<Boolean>
		field = MutableStateFlow(false)

	val songRating: StateFlow<Int>
		field = MutableStateFlow(0)

	init {
		viewModelScope.launch {
			player.uiState
				.map { it.currentSong?.id }
				.distinctUntilChanged()
				.collectLatest { songId ->
					if (songId != null) {
						songIsStarred.value = songRepository.isSongStarred(songId)
						songRating.value = songRepository.getSongRating(songId)
					} else {
						songIsStarred.value = false
						songRating.value = 0
					}
				}
		}
	}

	fun starSong(starred: Boolean) {
		viewModelScope.launch {
			runCatching {
				player.uiState.value.currentSong?.let { song ->
					songIsStarred.value = starred
					if (starred) {
						songRepository.starSong(song.id)
					} else {
						songRepository.unstarSong(song.id)
					}
				}
			}
		}
	}

	fun rateSong(rating: Int) {
		viewModelScope.launch {
			runCatching {
				player.uiState.value.currentSong?.let { song ->
					songRating.value = rating
					songRepository.rateSong(song.id, rating)
				}
			}
		}
	}
}
