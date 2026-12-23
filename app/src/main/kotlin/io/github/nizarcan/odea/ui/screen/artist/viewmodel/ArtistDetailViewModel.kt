/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.artist.viewmodel

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.database.dao.ArtistDao
import io.github.nizarcan.odea.database.mapper.toDomainModel
import io.github.nizarcan.odea.domain.manager.session.connectivity.ReachabilityFlow
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainArtist
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.repository.AlbumRepository
import io.github.nizarcan.odea.domain.repository.ArtistRepository
import io.github.nizarcan.odea.domain.repository.DbRepository
import io.github.nizarcan.odea.domain.repository.SongRepository
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.ui.core.UiState
import io.github.nizarcan.odea.util.Logger

@Immutable
data class ArtistState(
	val artist: DomainArtist,
	val albums: List<DomainAlbum>,
	val topSongs: List<DomainSong>,
	val appearsOnSongs: List<DomainSong> = emptyList(),
	val similarArtists: List<DomainArtist> = emptyList()
)

class ArtistDetailViewModel(
	private val artistId: String,
	private val repository: DbRepository,
	private val artistRepository: ArtistRepository,
	private val songRepository: SongRepository,
	private val albumRepository: AlbumRepository,
	private val artistDao: ArtistDao,
	private val albumDao: AlbumDao,
	reachability: ReachabilityFlow
) : ViewModel() {
	val artistState: StateFlow<UiState<ArtistState>>
		field = MutableStateFlow<UiState<ArtistState>>(UiState.Loading())

	val starred: StateFlow<Boolean>
		field = MutableStateFlow(false)

	val selectedSong: StateFlow<DomainSong?>
		field = MutableStateFlow(null)

	val selectedSongIsStarred: StateFlow<Boolean>
		field = MutableStateFlow(false)

	val selectedSongRating: StateFlow<Int>
		field = MutableStateFlow(0)

	val selectedAlbum: StateFlow<DomainAlbum?>
		field = MutableStateFlow(null)

	val selectedAlbumIsStarred: StateFlow<Boolean>
		field = MutableStateFlow(false)

	val selectedAlbumRating: StateFlow<Int>
		field = MutableStateFlow(0)

	val isReachable = reachability.isReachable

	val listState = LazyListState()

	init {
		loadArtistData()
	}

	private fun loadArtistData() {
		viewModelScope.launch {
			try {
				val (initialState, isStarred) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
					val artistEntity = artistDao.getArtistById(artistId)
						?: throw Exception("Artist not found in database")
					val domainArtist = artistEntity.toDomainModel()

					var albumsWithSongs =
						albumDao.getAlbumsByArtist(artistId).firstOrNull() ?: emptyList()

					if (albumsWithSongs.isEmpty()) {
						albumsWithSongs =
							albumDao.getAlbumsByArtistName(domainArtist.name).firstOrNull()
								?: emptyList()
					}

					val domainAlbums = albumsWithSongs.map { it.toDomainModel() }
					val mainAlbumIds = domainAlbums.map { it.id }

					val appearsOnSongs = songRepository.getAppearsOnSongsForArtist(
						artistId = artistId,
						artistName = domainArtist.name,
						excludedAlbumIds = mainAlbumIds
					)

					val allArtistSongs = (albumsWithSongs.flatMap { it.songs }.map { it.toDomainModel() } + appearsOnSongs)
						.distinctBy { it.id }

					val domainSongs = allArtistSongs
						.sortedByDescending { it.playCount }
						.take(12)

					val initialSimilarArtists = loadArtistsPreservingOrder(domainArtist.similarArtistIds)
					val starredFlag = artistRepository.isArtistStarred(domainArtist.id)

					ArtistState(
						artist = domainArtist,
						albums = domainAlbums,
						topSongs = domainSongs,
						appearsOnSongs = appearsOnSongs,
						similarArtists = initialSimilarArtists
					) to starredFlag
				}

				starred.value = isStarred
				artistState.value = UiState.Success(initialState)

				repository.fetchArtistMetadata(artistId)
					.onSuccess { updatedArtist ->
						val currentState = (artistState.value as? UiState.Success)?.data
						if (currentState != null) {
							val updatedSimilarArtists =
								loadArtistsPreservingOrder(updatedArtist.similarArtistIds)

							artistState.value = UiState.Success(
								currentState.copy(
									artist = updatedArtist,
									similarArtists = updatedSimilarArtists
								)
							)
						}
					}
					.onFailure { error ->
						Logger.e("ArtistDetailViewModel", "Failed to fetch artist metadata", error)
					}
			} catch (e: Exception) {
				artistState.value = UiState.Error(e)
			}
		}
	}

	private suspend fun loadArtistsPreservingOrder(ids: List<String>): List<DomainArtist> {
		if (ids.isEmpty()) return emptyList()
		val byId = artistDao.getArtistsByIds(ids).associateBy { it.artistId }
		return ids.mapNotNull { id -> byId[id]?.toDomainModel() }
	}

	fun selectSong(song: DomainSong) {
		viewModelScope.launch {
			selectedSong.value = song
			selectedSongIsStarred.value = songRepository.isSongStarred(song.id)
			selectedSongRating.value = songRepository.getSongRating(song.id)
		}
	}

	fun clearSelection() {
		selectedSong.value = null
	}

	fun selectAlbum(album: DomainAlbum) {
		viewModelScope.launch {
			selectedAlbum.value = album
			selectedAlbumIsStarred.value = albumRepository.isAlbumStarred(album.id)
			selectedAlbumRating.value = albumRepository.getAlbumRating(album.id)
		}
	}

	fun rateSelectedAlbum(rating: Int) {
		viewModelScope.launch {
			val selection = selectedAlbum.value ?: return@launch
			runCatching {
				selectedAlbumRating.value = rating
				albumRepository.rateAlbum(selection.id, rating)
			}
		}
	}

	fun clearAlbumSelection() {
		selectedAlbum.value = null
	}

	fun starSelectedSong() {
		viewModelScope.launch {
			val selection = selectedSong.value ?: return@launch
			runCatching {
				selectedSongIsStarred.value = true
				songRepository.starSong(selection.id)
				updateSongStarredInState(selection.id, kotlin.time.Clock.System.now())
			}
		}
	}

	fun unstarSelectedSong() {
		viewModelScope.launch {
			val selection = selectedSong.value ?: return@launch
			runCatching {
				selectedSongIsStarred.value = false
				songRepository.unstarSong(selection.id)
				updateSongStarredInState(selection.id, null)
			}
		}
	}

	private fun updateSongStarredInState(songId: String, starredAt: kotlin.time.Instant?) {
		val current = (artistState.value as? UiState.Success)?.data ?: return
		artistState.value = UiState.Success(
			current.copy(
				topSongs = current.topSongs.map { if (it.id == songId) it.copy(starredAt = starredAt) else it },
				appearsOnSongs = current.appearsOnSongs.map { if (it.id == songId) it.copy(starredAt = starredAt) else it }
			)
		)
	}

	fun rateSelectedSong(rating: Int) {
		viewModelScope.launch {
			val selection = selectedSong.value ?: return@launch
			runCatching {
				selectedSongRating.value = rating
				songRepository.rateSong(selection.id, rating)
			}
		}
	}

	fun starArtist(isStarred: Boolean) {
		val artist = (artistState.value as? UiState.Success)?.data?.artist ?: return
		viewModelScope.launch {
			runCatching {
				if (isStarred) {
					artistRepository.starArtist(artist.id)
				} else {
					artistRepository.unstarArtist(artist.id)
				}
				starred.value = isStarred
			}
		}
	}

	fun starAlbum(starred: Boolean) {
		viewModelScope.launch {
			val selection = selectedAlbum.value ?: return@launch
			runCatching {
				if (starred) {
					albumRepository.starAlbum(selection.id)
				} else {
					albumRepository.unstarAlbum(selection.id)
				}
				selectedAlbumIsStarred.value = starred
			}
		}
	}

	fun playArtistAlbums(player: PlayerRepository) {
		val songs = (artistState.value as? UiState.Success)?.data
			?.albums?.flatMap { it.songs }
			?: return

		if (songs.isEmpty()) return
		player.playNow(songs)
	}

	fun playArtistAlbumsShuffled(player: PlayerRepository) {
		val songs = (artistState.value as? UiState.Success)?.data
			?.albums?.flatMap { it.songs }
			?: return

		if (songs.isEmpty()) return
		player.playNow(songs.shuffled())
	}

}
