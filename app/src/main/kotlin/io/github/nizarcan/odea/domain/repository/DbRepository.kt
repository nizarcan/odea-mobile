/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.repository

import android.os.SystemClock
import androidx.room3.concurrent.AtomicInt
import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.database.CacheDatabase
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.database.dao.AudiobookDao
import io.github.nizarcan.odea.database.dao.ArtistDao
import io.github.nizarcan.odea.database.dao.GenreDao
import io.github.nizarcan.odea.database.dao.LyricDao
import io.github.nizarcan.odea.database.dao.PlaylistDao
import io.github.nizarcan.odea.database.dao.RadioDao
import io.github.nizarcan.odea.database.dao.SongDao
import io.github.nizarcan.odea.database.dao.SyncActionDao
import io.github.nizarcan.odea.database.entity.AlbumEntity
import io.github.nizarcan.odea.database.entity.BookMetadataEntity
import io.github.nizarcan.odea.database.entity.BookSeriesCrossRef
import io.github.nizarcan.odea.database.entity.GenreEntity
import io.github.nizarcan.odea.database.entity.SeriesEntity
import io.github.nizarcan.odea.database.entity.ArtistEntity
import io.github.nizarcan.odea.database.entity.PlaylistEntity
import io.github.nizarcan.odea.database.entity.PlaylistSongCrossRef
import io.github.nizarcan.odea.database.entity.SongEntity
import io.github.nizarcan.odea.database.mapper.toBookMetadataEntity
import io.github.nizarcan.odea.database.mapper.toDomainModel
import io.github.nizarcan.odea.database.mapper.toEntity
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainAlbumListType
import io.github.nizarcan.odea.domain.model.DomainArtist
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.domain.server.ServerException
import io.github.nizarcan.odea.util.Logger
import kotlin.coroutines.cancellation.CancellationException

class DbRepository(
	private val database: CacheDatabase,
	private val albumDao: AlbumDao,
	private val playlistDao: PlaylistDao,
	private val songDao: SongDao,
	private val genreDao: GenreDao,
	private val artistDao: ArtistDao,
	private val radioDao: RadioDao,
	private val lyricDao: LyricDao,
	private val syncDao: SyncActionDao,
	private val sessionManager: SessionManager,
	private val progressRepository: ProgressRepository,
	private val audiobookDao: AudiobookDao
) {
	private val concurrentRequestLimit = Semaphore(SYNC_CONCURRENCY)

	private val dbChunkSize = 500 // should be enough

	private companion object {
		const val SYNC_CONCURRENCY = 20
	}

	private suspend fun <T> runDbOp(block: suspend () -> T): Result<T> =
		withContext(Dispatchers.IO) {
			try {
				Result.success(block())
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				Result.failure(e)
			}
		}

	suspend fun removeEverything(): Result<Unit> = runDbOp {
		albumDao.clearAllAlbums()
		playlistDao.clearAllPlaylists()
		songDao.clearAllSongs()
		genreDao.clearAllGenres()
		artistDao.clearAllArtists()
		radioDao.clearAllRadios()
		lyricDao.clearAllLyrics()
		syncDao.clearAllActions()
		Logger.i("DbRepository", "Database wiped completely.")
	}

	suspend fun syncEverything(
		onProgress: suspend (Float, Int) -> Unit = { _, _ -> }
	): Result<Unit> = runDbOp {
		coroutineScope {
			val progressCallback = suspend { progress: Float, message: Int ->
				Logger.i("DbRepository", "$progress message=$message")
				onProgress(progress, message)
			}

			progressCallback(0.0f, R.string.info_syncing)

			val isAudiobookshelf = sessionManager.audiobooks != null
			val genresDeferred = if (!isAudiobookshelf) {
				async { syncGenres().getOrThrow() }
			} else null
			val radiosDeferred = async {
				try {
					syncRadios().getOrThrow()
				} catch (ex: ServerException) {
					Logger.e(
						tag = "DbRepository",
						msg = "could not sync radio stations, maybe this server doesn't support it",
						tr = ex
					)
				}
			}
			val artistsDeferred = async { syncArtists().getOrThrow() }
			val playlistsDeferred = async { syncPlaylists().getOrThrow() }

			genresDeferred?.await()
			radiosDeferred.await()
			artistsDeferred.await()
			val playlists = playlistsDeferred.await()
			progressCallback(0.08f, R.string.info_syncing_albums)

			val validAlbumIds = mutableSetOf<String>()
			val validSongIds = mutableSetOf<String>()

			val libraryResult = syncLibrarySongs { localProgress, message ->
				val globalProgress = 0.10f + (localProgress * 0.65f)
				progressCallback(globalProgress, message)
			}.getOrThrow()

			validAlbumIds.addAll(libraryResult.first)
			validSongIds.addAll(libraryResult.second)

			val totalPlaylists = playlists.size
			if (totalPlaylists > 0) {
				val completedPlaylists = AtomicInt(0)

				val playlistSongIdSets = playlists.map { playlist ->
					async {
						concurrentRequestLimit.withPermit {
							val playlistSongIds =
								syncPlaylistSongs(playlist.playlistId).getOrThrow()

							val done = completedPlaylists.incrementAndGet()
							val globalProgress = 0.75f + (0.25f * (done.toFloat() / totalPlaylists))
							progressCallback(globalProgress, R.string.info_syncing_playlists)
							playlistSongIds
						}
					}
				}.awaitAll()

				playlistSongIdSets.forEach { validSongIds.addAll(it) }
			}

			albumDao.deleteObsoleteAlbums(validAlbumIds)
			songDao.deleteObsoleteSongs(validSongIds)

			progressCallback(1.0f, R.string.info_syncing_finished)
		}
	}

	suspend fun syncLibrarySongs(
		onProgress: suspend (Float, Int) -> Unit = { _, _ -> }
	): Result<Pair<Set<String>, Set<String>>> = runDbOp {
		val pageSize = 500
		var offset = 0
		val allAlbumSummaries = mutableListOf<DomainAlbum>()

		onProgress(0.0f, R.string.info_syncing_albums)
		while (true) {
			val batch =
				sessionManager.api.getAlbums(
					DomainAlbumListType.AlphabeticalByName,
					pageSize,
					offset
				)
			if (batch.isEmpty()) break
			allAlbumSummaries.addAll(batch)
			if (batch.size < pageSize) break
			offset += pageSize
		}

		if (allAlbumSummaries.isEmpty()) return@runDbOp emptySet<String>() to emptySet()

		val totalAlbums = allAlbumSummaries.size
		val completedAlbums = AtomicInt(0)
		val audiobookSync = sessionManager.audiobooks != null
		var finalSongsSynced = 0

		val allValidAlbumIds = mutableSetOf<String>()
		val allValidSongIds = mutableSetOf<String>()
		val absGenreCounts = if (audiobookSync) mutableMapOf<String, Int>() else null

		onProgress(0.1f, R.string.info_syncing_albums)

		val summaryChannel = Channel<DomainAlbum>(capacity = Channel.UNLIMITED)
		allAlbumSummaries.forEach { summaryChannel.trySend(it) }
		summaryChannel.close()

		val albumChannel = Channel<DomainAlbum>(capacity = 100)
		val progressLock = Any()
		var lastReportedProgress = 0.1f
		var lastReportedAtMs = 0L

		coroutineScope {
			launch(Dispatchers.IO) {
				val workerCount = minOf(SYNC_CONCURRENCY, totalAlbums)
				List(workerCount) {
					launch {
						for (summary in summaryChannel) {
							try {
								val album = sessionManager.api.getAlbum(summary.id)

								val done = completedAlbums.incrementAndGet()
								val fetchProgress = 0.1f + (0.8f * (done.toFloat() / totalAlbums))
								val shouldEmit = synchronized(progressLock) {
									val now = SystemClock.elapsedRealtime()
									if (done == totalAlbums ||
										(fetchProgress - lastReportedProgress >= 0.02f &&
											now - lastReportedAtMs >= 250L)
									) {
										lastReportedProgress = fetchProgress
										lastReportedAtMs = now
										true
									} else {
										false
									}
								}
								if (shouldEmit) {
									onProgress(fetchProgress, R.string.info_syncing_albums)
								}

								albumChannel.send(album)
							} catch (e: Exception) {
								if (e is SerializationException) {
									Logger.e(
										"DbRepository",
										"could not deserialize album ${summary.id} (${summary.name}); skipping it",
										e
									)
								} else if (e.message != null && e.message!!.contains("DATA_NOT_FOUND")) {
									Logger.e(
										"DbRepository",
										"album with id ${summary.id} (${summary.name}) not found; skipping it",
										e
									)
								} else {
									throw e
								}
							}
						}
					}
				}.joinAll()
				albumChannel.close()
			}

			launch(Dispatchers.IO) {
				val albumBatch = mutableListOf<AlbumEntity>()
				val songBatch = mutableListOf<SongEntity>()
				val metadataBatch = mutableListOf<BookMetadataEntity>()
				val seriesAlbumIdsToClear = mutableListOf<String>()
				val seriesById = LinkedHashMap<String, SeriesEntity>()
				val seriesRefBatch = mutableListOf<BookSeriesCrossRef>()
				val summariesMap = allAlbumSummaries.associateBy { it.id }

				suspend fun flushChunk() {
					if (albumBatch.isEmpty() && songBatch.isEmpty()) return
					val albumsToWrite = albumBatch.toList()
					val songsToWrite = songBatch.toList()
					val metadataToWrite = metadataBatch.toList()
					val clearSeriesIds = seriesAlbumIdsToClear.toList()
					val seriesToWrite = seriesById.values.toList()
					val seriesRefsToWrite = seriesRefBatch.toList()

					database.useWriterConnection { transactor ->
						transactor.immediateTransaction {
							if (albumsToWrite.isNotEmpty()) albumDao.insertAlbums(albumsToWrite)
							if (songsToWrite.isNotEmpty()) songDao.insertSongs(songsToWrite)
							if (metadataToWrite.isNotEmpty()) audiobookDao.upsertBookMetadata(metadataToWrite)
							if (clearSeriesIds.isNotEmpty()) {
								clearSeriesIds.chunked(dbChunkSize).forEach {
									audiobookDao.deleteBookSeriesForAlbums(it)
								}
							}
							if (seriesToWrite.isNotEmpty()) audiobookDao.upsertSeries(seriesToWrite)
							if (seriesRefsToWrite.isNotEmpty()) audiobookDao.upsertBookSeries(seriesRefsToWrite)
						}
					}

					finalSongsSynced += songsToWrite.size
					albumBatch.clear()
					songBatch.clear()
					metadataBatch.clear()
					seriesAlbumIdsToClear.clear()
					seriesById.clear()
					seriesRefBatch.clear()
				}

				for (album in albumChannel) {
					val summary = summariesMap[album.id]
					// summaries may not carry artist data (ABS list items have no author ids); a blank
					// override would clobber the (correct) values from the full album
					val albumEntity = album.toEntity(
						artistIdOverride = summary?.artistId?.takeIf { it.isNotBlank() },
						artistNameOverride = summary?.artistName?.takeIf { it.isNotBlank() }
					)
					albumBatch.add(albumEntity)
					allValidAlbumIds.add(albumEntity.albumId)

					if (absGenreCounts != null) {
						for (genre in albumEntity.genres) {
							if (genre.isNotBlank()) {
								absGenreCounts[genre] = (absGenreCounts[genre] ?: 0) + 1
							}
						}
					}

					if (audiobookSync) {
						album.toBookMetadataEntity()?.let(metadataBatch::add)
						seriesAlbumIdsToClear.add(album.id)

						album.bookMetadata?.series.orEmpty().forEach { series ->
							seriesById.putIfAbsent(
								series.id,
								SeriesEntity(
									seriesId = series.id,
									name = series.name,
									description = null
								)
							)
							seriesRefBatch += BookSeriesCrossRef(
								albumId = album.id,
								seriesId = series.id,
								sequence = series.sequence
							)
						}
					}

					album.songs.forEach { song ->
						val songEntity = song.toEntity(
							artistIdOverride = albumEntity.artistId
								.takeIf { song.artistId.isBlank() && it.isNotBlank() },
							artistNameOverride = albumEntity.artistName
								.takeIf { song.artistName.isNullOrBlank() && !it.isNullOrBlank() }
						)
						songBatch.add(songEntity)
						allValidSongIds.add(songEntity.songId)
					}

					if (albumBatch.size >= dbChunkSize || songBatch.size >= 1500) {
						flushChunk()
					}
				}

				flushChunk()
			}
		}

		if (absGenreCounts != null) {
			val genreEntities = absGenreCounts.map { (name, count) ->
				GenreEntity(genreName = name, songCount = 0, albumCount = count)
			}
			database.useWriterConnection { transactor ->
				transactor.immediateTransaction {
					genreEntities.chunked(dbChunkSize).forEach { genreDao.insertGenres(it) }
					genreDao.deleteObsoleteGenres(absGenreCounts.keys)
				}
			}
		}

		Logger.i(
			"DbRepository",
			"- Sync result: $totalAlbums albums, $finalSongsSynced songs"
		)

		// series descriptions and progress are not part of the album payload
		if (sessionManager.audiobooks != null) {
			runCatching { syncSeries() }
		}
		if (sessionManager.progress != null) {
			runCatching { progressRepository.refreshFromServer() }
		}

		onProgress(1.0f, R.string.info_syncing_saved)
		allValidAlbumIds to allValidSongIds
	}

	private suspend fun syncSeries() {
		val server = sessionManager.audiobooks ?: return
		val series = server.getSeries()
		if (series.isEmpty()) return

		val entities = series.map { item ->
			SeriesEntity(
				seriesId = item.id,
				name = item.name,
				description = item.description
			)
		}

		entities.chunked(dbChunkSize).forEach { audiobookDao.upsertSeries(it) }
		audiobookDao.deleteSeriesNotIn(series.map { it.id })
	}

	suspend fun syncPlaylists(): Result<List<PlaylistEntity>> = runDbOp {
		val remotePlaylists = sessionManager.api.getPlaylists()
		val playlistEntities = remotePlaylists.map { it.toEntity() }
		val validPlaylistIds = playlistEntities.map { it.playlistId }.toSet()

		playlistEntities.chunked(dbChunkSize).forEach { chunk ->
			playlistDao.insertPlaylists(chunk)
		}

		playlistDao.deleteObsoletePlaylists(validPlaylistIds)

		Logger.i("DbRepository", "- Playlist sync result: ${playlistEntities.size} playlists found")

		playlistEntities
	}

	suspend fun savePlaylistSongs(playlist: DomainPlaylist): Set<String> {
		val songEntities = playlist.songs.map { it.toEntity() }
		val songIds = songEntities.mapTo(HashSet(songEntities.size)) { it.songId }

		database.useWriterConnection { transactor ->
			transactor.immediateTransaction {
				if (songEntities.isNotEmpty()) {
					songEntities.chunked(dbChunkSize).forEach { chunk ->
						songDao.insertSongs(chunk)
					}

					val crossRefs = songEntities.mapIndexed { index, it ->
						PlaylistSongCrossRef(
							playlistId = playlist.id,
							songId = it.songId,
							position = index
						)
					}

					playlistDao.replacePlaylistSongs(playlist.id, crossRefs)
				} else {
					playlistDao.deletePlaylistSongCrossRefs(playlist.id)
				}
			}
		}

		Logger.i("DbRepository", "- Playlist [${playlist.id}] synced: ${songEntities.size} songs")
		return songIds
	}

	suspend fun syncPlaylistSongs(playlistId: String): Result<Set<String>> = runDbOp {
		val playlist = try {
			sessionManager.api.getPlaylist(playlistId)
		} catch (e: Exception) {
			if (e is SerializationException) {
				Logger.e(
					"DbRepository",
					"could not deserialize playlist $playlistId; skipping it",
					e
				)
				return@runDbOp emptySet()
			} else {
				throw e
			}
		}
		savePlaylistSongs(playlist)
	}

	suspend fun syncGenres(): Result<Unit> = runDbOp {
		val remoteGenres = sessionManager.api.getGenres()
		val entities = remoteGenres.map { it.toEntity() }

		entities.chunked(dbChunkSize).forEach { chunk ->
			genreDao.insertGenres(chunk)
		}
		genreDao.deleteObsoleteGenres(entities.map { it.genreName }.toSet())

		Logger.i("DbRepository", "- Genres Synced: ${entities.size} genres found")
	}

	suspend fun syncArtists(): Result<Unit> = runDbOp {
		//val pageSize = 500
		//var offset = 0
		val artists = mutableListOf<ArtistEntity>()

		// reverting this for now
		// see https://github.com/ssalggnikool/Navic/issues/521

		//try {
		//	while (true) {
		//		val batch = sessionManager.api.searchID3(
		//			query = "", artistCount = pageSize, artistOffset = offset
		//		).artists.map { it.toEntity() }
		//		if (batch.isEmpty()) break
		//		artists.addAll(batch)
		//		if (batch.size < pageSize) break
		//		offset += pageSize
		//	}
		//	// because some servers like to not give an error...?
		//	require(artists.isNotEmpty())
		//} catch (ex: Exception) {
		//	Logger.w(
		//		"DbRepository",
		//		"could not sync artists from search3 endpoint, trying getArtists",
		//		ex
		//	)
		//	artists.clear()

		val batch = sessionManager.api.getArtists()
			.map { it.toEntity() }
		artists.addAll(batch)
		//}

		artists.chunked(dbChunkSize).forEach { chunk ->
			artistDao.insertArtists(chunk)
		}
		artistDao.deleteObsoleteArtists(artists.map { it.artistId }.toSet())

		Logger.i("DbRepository", "- Artists Synced: ${artists.size} artists found")
	}

	suspend fun syncRadios(): Result<Unit> = runDbOp {
		val remoteRadios = sessionManager.radio?.getRadioStations().orEmpty()
		val entities = remoteRadios.map { it.toEntity() }

		entities.chunked(dbChunkSize).forEach { chunk ->
			radioDao.insertRadios(chunk)
		}
		radioDao.deleteObsoleteRadios(entities.map { it.radioId }.toSet())

		Logger.i("DbRepository", "- Radios Synced: ${entities.size} stations found")
	}

	suspend fun fetchArtistMetadata(artistId: String): Result<DomainArtist> = runDbOp {
		val artistInfo = sessionManager.api.getArtistInfo(artistId)
		val simIds = artistInfo.similarArtists.map { it.id }

		val currentEntity = artistDao.getArtistById(artistId)
			?: throw Exception("Artist not found in local DB")

		val updatedEntity = currentEntity.copy(
			biography = artistInfo.biography,
			similarArtistIds = simIds,
			lastFmUrl = artistInfo.lastFmUrl
		)

		artistDao.insertArtist(updatedEntity)

		updatedEntity.toDomainModel()
	}
}
