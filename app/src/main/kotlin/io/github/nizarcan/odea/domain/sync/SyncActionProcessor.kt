/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.sync

import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import io.github.nizarcan.odea.database.CacheDatabase
import io.github.nizarcan.odea.database.dao.PlaylistDao
import io.github.nizarcan.odea.database.dao.SyncActionDao
import io.github.nizarcan.odea.database.entity.CreatePlaylistContent
import io.github.nizarcan.odea.database.entity.PlaylistSongCrossRef
import io.github.nizarcan.odea.database.entity.ProgressSyncContent
import io.github.nizarcan.odea.database.entity.SyncActionType
import io.github.nizarcan.odea.database.mapper.toEntity
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.repository.ProgressRepository
import io.github.nizarcan.odea.util.Logger
import kotlin.time.Duration.Companion.milliseconds

class SyncActionProcessor(
	private val database: CacheDatabase,
	private val syncDao: SyncActionDao,
	private val playlistDao: PlaylistDao,
	private val sessionManager: SessionManager,
	private val progressRepository: ProgressRepository
) {
	suspend fun processPending(): Result<Unit> {
		try {
			while (true) {
				val actions = syncDao.getPendingActions()
				if (actions.isEmpty()) {
					return Result.success(Unit)
				}

				val hasProgressActions = actions.any { it.actionType == SyncActionType.PROGRESS }
				val remoteProgressByAlbum = if (hasProgressActions) {
					val progressServer = sessionManager.progress
					if (progressServer != null) {
						runCatching { progressServer.getAllProgress() }
							.getOrNull()
							?.associateBy { it.albumId }
					} else null
				} else null

				for ((id, actionType, itemId, content, time) in actions) {
					when (actionType) {
						SyncActionType.STAR -> sessionManager.api.star(itemId)
						SyncActionType.UNSTAR -> sessionManager.api.unstar(itemId)
						SyncActionType.DELETE_PLAYLIST ->
							sessionManager.api.deletePlaylist(itemId)

						SyncActionType.SCROBBLE -> sessionManager.api.scrobble(
							itemId,
							submission = true,
							time = time
						)

						SyncActionType.STAR_0 -> sessionManager.api.setRating(itemId, 0)
						SyncActionType.STAR_1 -> sessionManager.api.setRating(itemId, 1)
						SyncActionType.STAR_2 -> sessionManager.api.setRating(itemId, 2)
						SyncActionType.STAR_3 -> sessionManager.api.setRating(itemId, 3)
						SyncActionType.STAR_4 -> sessionManager.api.setRating(itemId, 4)
						SyncActionType.STAR_5 -> sessionManager.api.setRating(itemId, 5)

						SyncActionType.PROGRESS -> {
							val payload = content?.let {
								try {
									Json.decodeFromString<ProgressSyncContent>(it)
								} catch (_: Exception) {
									null
								}
							}

							if (payload != null) {
								val progress = sessionManager.progress
								if (progress != null) {
									// another device may have listened to the book after this update was
									// queued, in that case the server position wins
									val remote = if (remoteProgressByAlbum != null) {
										remoteProgressByAlbum[payload.albumId]
									} else {
										runCatching { progress.getProgress(payload.albumId) }.getOrNull()
									}
									val remoteUpdatedAt = remote
										?.lastUpdate
										?.toEpochMilliseconds()

									val isStale = payload.updatedAtMs > 0L &&
										remoteUpdatedAt != null &&
										remoteUpdatedAt > payload.updatedAtMs

									if (isStale) {
										Logger.i(
											"SyncActionProcessor",
											"Skipping stale progress for ${payload.albumId}: " +
												"server ${remoteUpdatedAt}ms > queued ${payload.updatedAtMs}ms"
										)
									} else {
										progress.updateProgress(
											albumId = payload.albumId,
											currentTime = payload.currentTimeMs.milliseconds,
											duration = payload.durationMs.milliseconds,
											isFinished = payload.isFinished
										)
									}
								}
							}
						}

						SyncActionType.CREATE_PLAYLIST -> {
							val contentObj = content?.let {
								try {
									Json.decodeFromString<CreatePlaylistContent>(it)
								} catch (_: Exception) {
									null
								}
							}
							val name = contentObj?.name
							val songIds = contentObj?.songIds ?: emptyList()

							if (!name.isNullOrBlank()) {
								val remotePlaylist = sessionManager.api.createPlaylist(name, songIds)
								val remoteEntity = remotePlaylist.toEntity()
								val remoteCrossRefs = if (remotePlaylist.songs.isNotEmpty()) {
									remotePlaylist.songs.mapIndexed { index, song ->
										PlaylistSongCrossRef(playlistId = remotePlaylist.id, songId = song.id, position = index)
									}
								} else {
									songIds.mapIndexed { index, songId ->
										PlaylistSongCrossRef(playlistId = remotePlaylist.id, songId = songId, position = index)
									}
								}

								database.useWriterConnection { transactor ->
									transactor.immediateTransaction {
										playlistDao.deletePlaylist(itemId)
										playlistDao.insertPlaylist(remoteEntity)
										playlistDao.insertPlaylistSongCrossRefs(remoteCrossRefs)
										syncDao.updateItemId(oldItemId = itemId, newItemId = remotePlaylist.id)
									}
								}
							}
						}
					}

					syncDao.removeAction(id)
					Logger.i(
						"SyncActionProcessor",
						"Successfully synced $actionType for $itemId"
					)
				}

				// replaying progress may have changed the continue listening shelf
				if (hasProgressActions) {
					runCatching { progressRepository.refreshFromServer() }
				}
			}
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			Logger.e("SyncActionProcessor", "Network failed. Action left in queue.", e)
			return Result.failure(e)
		}
	}
}
