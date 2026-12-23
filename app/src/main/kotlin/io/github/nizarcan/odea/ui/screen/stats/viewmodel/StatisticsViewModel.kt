/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.stats.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.database.dao.ArtistDao
import io.github.nizarcan.odea.database.dao.SongDao
import io.github.nizarcan.odea.database.mapper.toDomainModel
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainArtist
import io.github.nizarcan.odea.domain.model.DomainSong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

data class ArtistStats(
	val artist: DomainArtist,
	val playCount: Int,
	val listeningTime: Duration
)

data class AlbumStats(
	val album: DomainAlbum,
	val playCount: Int,
	val listeningTime: Duration
)

data class SongStats(
	val song: DomainSong,
	val playCount: Int,
	val listeningTime: Duration
)

data class StatisticsState(
	val totalPlays: Int = 0,
	val totalDuration: Duration = Duration.ZERO,
	val topSongs: List<SongStats> = emptyList(),
	val topAlbums: List<AlbumStats> = emptyList(),
	val topArtists: List<ArtistStats> = emptyList(),
	val isLoading: Boolean = true
)

class StatisticsViewModel(
	private val songDao: SongDao,
	private val artistDao: ArtistDao,
	private val albumDao: AlbumDao
) : ViewModel() {

	val starredSongsCount: StateFlow<Int> = songDao
		.getStarredSongsCount()
		.distinctUntilChanged()
		.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

	val state: StateFlow<StatisticsState> = combine(
		songDao.getTotalPlayCount().map { it ?: 0 }.distinctUntilChanged(),
		songDao.getTotalListeningTime().map { (it ?: 0L).milliseconds }.distinctUntilChanged(),
		songDao.getTopSongs(10).distinctUntilChanged().map { songs ->
			songs.map { song ->
				SongStats(
					song = song.toDomainModel(),
					playCount = song.playCount,
					listeningTime = song.duration * song.playCount
				)
			}
		},
		songDao.getTopAlbumAggregates(10).distinctUntilChanged().map { rows ->
			if (rows.isEmpty()) return@map emptyList()
			val albumsById = albumDao.getAlbumEntitiesByIds(rows.map { it.albumId })
				.associateBy { it.albumId }
			rows.mapNotNull { row ->
				albumsById[row.albumId]?.toDomainModel()?.let { album ->
					AlbumStats(album, row.playCount, row.listeningTimeMs.milliseconds)
				}
			}
		},
		songDao.getTopArtistAggregates(10).distinctUntilChanged().map { rows ->
			if (rows.isEmpty()) return@map emptyList()
			val artistsById = artistDao.getArtistsByIds(rows.map { it.artistId })
				.associateBy { it.artistId }
			rows.mapNotNull { row ->
				artistsById[row.artistId]?.toDomainModel()?.let { artist ->
					ArtistStats(artist, row.playCount, row.listeningTimeMs.milliseconds)
				}
			}
		}
	) { total, duration, songs, albums, artists ->
		StatisticsState(
			totalPlays = total,
			totalDuration = duration,
			topSongs = songs,
			topAlbums = albums,
			topArtists = artists,
			isLoading = false
		)
	}
		.flowOn(Dispatchers.IO)
		.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatisticsState())
}
