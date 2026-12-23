/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.playlist.viewmodel

import androidx.compose.foundation.text.input.TextFieldState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.serialization.json.Json
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.database.dao.PlaylistDao
import io.github.nizarcan.odea.database.dao.SongDao
import io.github.nizarcan.odea.database.entity.CreatePlaylistContent
import io.github.nizarcan.odea.database.entity.PlaylistEntity
import io.github.nizarcan.odea.database.entity.PlaylistSongCrossRef
import io.github.nizarcan.odea.database.entity.SyncActionType
import io.github.nizarcan.odea.database.mapper.toDomainModel
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.SyncManager
import io.github.nizarcan.odea.domain.manager.ui.SnackBarManager
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.ui.core.UiState
import io.github.nizarcan.odea.ui.viewmodel.AsyncViewModel
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Duration

class PlaylistCreateDialogViewModel(
	private val songIds: List<String>,
	private val playlistDao: PlaylistDao,
	private val songDao: SongDao,
	private val syncManager: SyncManager,
	private val sessionManager: SessionManager,
	private val snackBarManager: SnackBarManager
) : AsyncViewModel<Nothing?>(UiState.Success(null)) {
	private val _events = Channel<Event>()
	val events = _events.receiveAsFlow()

	val name = TextFieldState()

	fun create() {
		launch {
			setLoading()
			val playlistName = name.text.toString().trim()
			val localId = "local_${UUID.randomUUID()}"
			val now = Clock.System.now()

			val songs = songDao.getSongsByIds(songIds)
			val totalDuration = songs.map { it.duration }.fold(Duration.ZERO) { acc, dur -> acc + dur }

			val entity = PlaylistEntity(
				playlistId = localId,
				name = playlistName,
				comment = null,
				owner = sessionManager.username,
				coverArtId = songs.firstOrNull()?.coverArtId,
				songCount = songIds.size,
				duration = totalDuration,
				public = false,
				readOnly = false,
				createdAt = now,
				modifiedAt = now,
				validUntil = null,
				allowedUsers = emptyList()
			)

			playlistDao.insertPlaylist(entity)
			val crossRefs = songIds.mapIndexed { index, songId ->
				PlaylistSongCrossRef(playlistId = localId, songId = songId, position = index)
			}
			playlistDao.insertPlaylistSongCrossRefs(crossRefs)

			val content = Json.encodeToString(CreatePlaylistContent(name = playlistName, songIds = songIds))
			syncManager.enqueueAction(
				actionType = SyncActionType.CREATE_PLAYLIST,
				itemId = localId,
				content = content
			)

			snackBarManager.notify(R.string.notice_created_playlist, playlistName)
			setSuccess(null)

			val createdPlaylist = playlistDao.getPlaylistById(localId)?.toDomainModel()
				?: entity.toDomainModel()
			_events.send(Event.Dismiss(createdPlaylist))
		}
	}

	sealed class Event {
		data class Dismiss(val playlist: DomainPlaylist) : Event()
	}
}
