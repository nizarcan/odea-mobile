/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.search.viewmodel

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.database.mapper.toDomainModel
import io.github.nizarcan.odea.domain.manager.session.connectivity.ReachabilityFlow
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainArtist
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.repository.AlbumRepository
import io.github.nizarcan.odea.domain.repository.ArtistRepository
import io.github.nizarcan.odea.domain.repository.SearchRepository
import io.github.nizarcan.odea.domain.repository.SongRepository
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.ui.core.UiState
import kotlin.time.Duration.Companion.milliseconds

@OptIn(FlowPreview::class)
class SearchViewModel(
	private val repository: SearchRepository,
	private val songRepository: SongRepository,
	private val albumRepository: AlbumRepository,
	private val artistRepository: ArtistRepository,
	private val albumDao: AlbumDao,
	reachability: ReachabilityFlow
) : ViewModel() {
	val searchState: StateFlow<UiState<List<Any>>>
		field = MutableStateFlow<UiState<List<Any>>>(UiState.Success(emptyList()))

	val searchHistory: StateFlow<List<String>>
		field = MutableStateFlow<List<String>>(emptyList())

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

	val selectedArtist: StateFlow<DomainArtist?>
		field = MutableStateFlow(null)

	val selectedArtistIsStarred: StateFlow<Boolean>
		field = MutableStateFlow(false)

	val searchQuery = TextFieldState()

	val isReachable = reachability.isReachable

	val gridState = LazyGridState()

	init {
		viewModelScope.launch {
			snapshotFlow { searchQuery.text }
				.debounce(300.milliseconds)
				.collectLatest { queryText ->
					val query = queryText.toString()
					if (query.isBlank()) {
						searchState.value = UiState.Success(emptyList())
					} else {
						searchState.value = UiState.Loading()
						try {
							searchState.value = UiState.Success(repository.search(query))
						} catch (e: Exception) {
							if (e !is CancellationException) {
								searchState.value = UiState.Error(e)
							}
						}
					}
				}
		}
	}

	fun addToSearchHistory(query: String) {
		if (query.isBlank()) return
		val current = searchHistory.value.toMutableList()
		if (current.contains(query)) {
			current.remove(query)
		}
		current.add(0, query)
		searchHistory.value = current.take(10)
	}

	fun removeFromSearchHistory(query: String) {
		val current = searchHistory.value.toMutableList()
		current.remove(query)
		searchHistory.value = current
	}

	fun selectSong(song: DomainSong) {
		viewModelScope.launch {
			selectedSong.value = song
			selectedSongIsStarred.value = songRepository.isSongStarred(song.id)
			selectedSongRating.value = songRepository.getSongRating(song.id)
		}
	}

	fun starSelectedSong(starred: Boolean) {
		viewModelScope.launch {
			val selection = selectedSong.value ?: return@launch
			runCatching {
				if (starred) {
					songRepository.starSong(selection.id)
				} else {
					songRepository.unstarSong(selection.id)
				}
				selectedSongIsStarred.value = starred
			}
		}
	}

	fun rateSelectedSong(rating: Int) {
		viewModelScope.launch {
			val selection = selectedSong.value ?: return@launch
			runCatching {
				songRepository.rateSong(selection.id, rating)
				selectedSongRating.value = rating
			}
		}
	}

	fun clearSelectedSong() {
		selectedSong.value = null
	}

	fun selectAlbum(album: DomainAlbum) {
		viewModelScope.launch {
			selectedAlbum.value = album
			selectedAlbumIsStarred.value = albumRepository.isAlbumStarred(album.id)
			selectedAlbumRating.value = albumRepository.getAlbumRating(album.id)
		}
	}

	fun clearSelectedAlbum() {
		selectedAlbum.value = null
	}

	fun starSelectedAlbum(starred: Boolean) {
		viewModelScope.launch {
			val selection = selectedAlbum.value ?: return@launch
			runCatching {
				if (starred) albumRepository.starAlbum(selection.id)
				else albumRepository.unstarAlbum(selection.id)
				selectedAlbumIsStarred.value = starred
			}
		}
	}

	fun rateSelectedAlbum(rating: Int) {
		viewModelScope.launch {
			val selection = selectedAlbum.value ?: return@launch
			runCatching {
				albumRepository.rateAlbum(selection.id, rating)
				selectedAlbumRating.value = rating
			}
		}
	}

	fun selectArtist(artist: DomainArtist) {
		viewModelScope.launch {
			selectedArtist.value = artist
			selectedArtistIsStarred.value = artistRepository.isArtistStarred(artist.id)
		}
	}

	fun clearSelectedArtist() {
		selectedArtist.value = null
	}

	fun starSelectedArtist(starred: Boolean) {
		viewModelScope.launch {
			val selection = selectedArtist.value ?: return@launch
			runCatching {
				if (starred) artistRepository.starArtist(selection.id)
				else artistRepository.unstarArtist(selection.id)
				selectedArtistIsStarred.value = starred
			}
		}
	}

	fun playSelectedArtistAlbumsNext(player: PlayerRepository) {
		viewModelScope.launch {
			val selection = selectedArtist.value ?: return@launch
			val albums = albumDao.getAlbumsByArtist(selection.id).firstOrNull().orEmpty()
			albums.forEach { player.playNext(it.toDomainModel()) }
		}
	}

	fun addSelectedArtistAlbumsToQueue(player: PlayerRepository) {
		viewModelScope.launch {
			val selection = selectedArtist.value ?: return@launch
			val albums = albumDao.getAlbumsByArtist(selection.id).firstOrNull().orEmpty()
			albums.forEach { player.appendQueue(it.toDomainModel()) }
		}
	}
}
