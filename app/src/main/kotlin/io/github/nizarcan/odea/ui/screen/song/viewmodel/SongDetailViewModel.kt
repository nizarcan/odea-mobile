/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.song.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.repository.CollectionRepository
import io.github.nizarcan.odea.ui.core.UiState
import io.github.nizarcan.odea.util.Logger
import io.github.nizarcan.odea.util.toFileSize
import io.github.nizarcan.odea.util.toHoursMinutesSeconds

class SongDetailViewModel(
	songId: String,
	private val repository: CollectionRepository,
) : ViewModel() {
	val songState: StateFlow<UiState<DomainSong>>
		field = MutableStateFlow<UiState<DomainSong>>(UiState.Loading())

	val info: StateFlow<List<Pair<Int, String?>>>
		field = MutableStateFlow(emptyList())

	init {
		viewModelScope.launch {
			val song = repository.getSongById(songId)
			if (song != null) {
				showSong(song)
				runCatching { repository.getServerFilePath(songId) }
					.onFailure { Logger.w("SongDetailViewModel", "could not load the file path", it) }
					.getOrNull()
					?.let { showSong(song.copy(filePath = it)) }
			} else {
				songState.value = UiState.Error(Exception("Unknown song"))
			}
		}
	}

	private fun showSong(song: DomainSong) {
		songState.value = UiState.Success(song)
		info.value = getInfo(song)
	}

	fun getInfo(song: DomainSong): PersistentList<Pair<Int, String?>> =
		persistentListOf(
			R.string.info_track_name to song.title,
			R.string.info_track_artist to song.artistName,
			R.string.info_track_album to song.albumTitle,

			R.string.info_track_number to song.trackNumber.toString(),
			R.string.info_track_disc_number to song.discNumber.toString(),
			R.string.info_track_year to song.year.toString(),
			R.string.info_track_genre to song.genre,

			R.string.info_track_duration to song.duration.toHoursMinutesSeconds(),
			R.string.info_track_format to song.mimeType,
			R.string.info_track_bitrate to song.bitRate?.let { "$it kbps" },
			R.string.info_track_bit_depth to song.bitDepth?.toString(),
			R.string.info_track_sampling_rate to song.sampleRate?.let { "$it Hz" },
			R.string.info_track_channel_count to song.audioChannelCount?.toString(),

			R.string.info_track_file_size to song.fileSize.toFileSize(),
			R.string.info_track_path to song.filePath,

			R.string.info_track_replay_gain to song.replayGain?.trackGain?.let { "$it dB" },
			R.string.info_album_replay_gain to song.replayGain?.albumGain?.let { "$it dB" },
			R.string.title_statistics to song.playCount.toString()
		)
}
