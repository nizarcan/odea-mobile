/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.collection.viewmodel

import androidx.compose.foundation.lazy.LazyListState
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.signedInTransitions
import io.github.nizarcan.odea.domain.manager.session.SessionState
import io.github.nizarcan.odea.domain.manager.session.connectivity.ReachabilityFlow
import io.github.nizarcan.odea.domain.manager.ui.SnackBarManager
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainAlbumInfo
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.DomainSongCollection
import io.github.nizarcan.odea.domain.repository.AlbumRepository
import io.github.nizarcan.odea.domain.repository.CollectionRepository
import io.github.nizarcan.odea.domain.repository.SongRepository
import io.github.nizarcan.odea.ui.viewmodel.AsyncViewModel
import io.github.nizarcan.odea.util.Logger

data class CollectionViewState(
	val collection: DomainSongCollection? = null,
	val isCoverAbsent: Boolean = false,
	val starred: Boolean = false,
	val rating: Int = 0,
	val albumInfo: DomainAlbumInfo? = null,
	val selectedSong: DomainSong? = null,
	val selectedIndex: Int? = null,
	val selectedAlbum: DomainAlbum? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class CollectionDetailViewModel(
	private val collectionId: String,
	private val repository: CollectionRepository,
	private val songRepository: SongRepository,
	private val albumRepository: AlbumRepository,
	private val sessionManager: SessionManager,
	private val snackBarManager: SnackBarManager,
	reachability: ReachabilityFlow
) : AsyncViewModel<CollectionViewState>() {

	init {
		execute {
			CollectionViewState(
				collection = repository.getLocalData(collectionId)
			)
		}
	}

	val listState = LazyListState()

	val isReachable = reachability.isReachable

	val pagedSongs: Flow<PagingData<DomainSong>> = repository
		.getPagedPlaylistSongs(collectionId)
		.cachedIn(viewModelScope)

	val otherAlbums = uiState
		.map { state ->
			(state.data?.collection as? DomainAlbum)?.let { it.artistId to it.id }
		}
		.distinctUntilChanged()
		.flatMapLatest { pair ->
			pair?.let { (artistId, albumId) -> repository.getOtherAlbums(artistId, albumId) } ?: emptyFlow()
		}
		.stateIn(
			scope = viewModelScope,
			started = SharingStarted.Lazily,
			initialValue = emptyList()
		)

	init {
		launch {
			sessionManager.sessionState.signedInTransitions().collect { refreshCollection(false) }
		}
	}

	fun refreshCollection(fullRefresh: Boolean) = launch {
		val collection = repository.getCollection(fullRefresh, collectionId)
		val state = if (collection is DomainAlbum) {
			CollectionViewState(
				collection = collection,
				starred = albumRepository.isAlbumStarred(collection.id),
				rating = albumRepository.getAlbumRating(collection.id),
				albumInfo = repository.getAlbumInfo(collectionId)
			)
		} else {
			CollectionViewState(
				collection = collection,
				isCoverAbsent = runCatching {
					repository.isPlaylistCoverAbsent(collectionId)
				}.getOrDefault(false)
			)
		}
		setSuccess(state)
	}

	/** Picks up local changes such as stars and ratings, the server is not asked. */
	fun reloadLocalState() = launch {
		val collection = repository.getLocalData(collectionId)
		val album = collection as? DomainAlbum
		val isStarred = album != null && albumRepository.isAlbumStarred(album.id)
		val rating = album?.let { albumRepository.getAlbumRating(it.id) } ?: 0
		updateData { it.copy(collection = collection, starred = isStarred, rating = rating) }
	}

	fun selectSong(song: DomainSong, index: Int) = updateData {
		it.copy(
			selectedSong = song,
			selectedIndex = index
		)
	}

	fun selectAlbum(album: DomainAlbum) = updateData {
		it.copy(
			selectedAlbum = album
		)
	}

	fun clearSelection() = updateData {
		it.copy(selectedSong = null, selectedAlbum = null)
	}

	fun uploadPlaylistCover(bytes: ByteArray, contentType: String?) {
		val playlist = data?.collection as? DomainPlaylist ?: return
		launch {
			runCatching {
				repository.uploadPlaylistCover(playlist.id, bytes, contentType)
			}.onSuccess {
				snackBarManager.notify(R.string.notice_cover_uploaded)
				refreshCollection(true)
			}.onFailure {
				Logger.e("CollectionDetailViewModel", "playlist cover upload failed", it)
				snackBarManager.notify(R.string.notice_cover_upload_failed)
			}
		}
	}

	fun removePlaylistCover() {
		val playlist = data?.collection as? DomainPlaylist ?: return
		launch {
			runCatching {
				repository.removePlaylistCover(playlist.id)
			}.onSuccess {
				snackBarManager.notify(R.string.notice_cover_removed)
				refreshCollection(true)
			}.onFailure {
				Logger.e("CollectionDetailViewModel", "playlist cover removal failed", it)
				snackBarManager.notify(R.string.notice_cover_removal_failed)
			}
		}
	}

	fun removeFromPlaylist() {
		val index = uiState.value.data?.selectedIndex ?: return
		launch {
			repository.removeSongFromPlaylist(collectionId, index)
			snackBarManager.notify(R.string.notice_removed_from_playlist)
			refreshCollection(true)
		}
		clearSelection()
	}

	fun starSelectedSong() = launch {
		val selection = uiState.value.data?.selectedSong ?: return@launch
		songRepository.starSong(selection.id)
		reloadLocalState()
	}

	fun unstarSelectedSong() = launch {
		val selection = uiState.value.data?.selectedSong ?: return@launch
		songRepository.unstarSong(selection.id)
		reloadLocalState()
	}

	fun rateSelectedSong(rating: Int) = launch {
		val selection = uiState.value.data?.selectedSong ?: return@launch
		songRepository.rateSong(selection.id, rating)
	}

	fun rateAlbum(newRating: Int) = launch {
		(uiState.value.data?.collection as? DomainAlbum)?.let { album ->
			albumRepository.rateAlbum(album.id, newRating)
		}
	}

	fun starAlbum(starred: Boolean) {
		launch {
			val collection = data?.collection
			if (collection !is DomainAlbum) return@launch
			if (starred) {
				albumRepository.starAlbum(collection.id)
			} else {
				albumRepository.unstarAlbum(collection.id)
			}
			reloadLocalState()
		}
	}

	fun rateSelectedAlbum(rating: Int) {
		launch {
			data?.selectedAlbum?.let { albumRepository.rateAlbum(it.id, rating) }
		}
	}

	fun starSelectedAlbum(starred: Boolean) {
		launch {
			val album = data?.selectedAlbum ?: return@launch
			if (starred) {
				albumRepository.starAlbum(album.id)
			} else {
				albumRepository.unstarAlbum(album.id)
			}
		}
	}

}
