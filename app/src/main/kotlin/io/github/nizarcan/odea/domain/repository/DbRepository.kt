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
import io.github.nizarcan.odea.domain.manager.session.MetadataCache
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainAlbumListType
import io.github.nizarcan.odea.domain.model.DomainArtist
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.SyncedPlaylist
import io.github.nizarcan.odea.domain.server.BulkSongServer
import io.github.nizarcan.odea.domain.server.ServerException
import io.github.nizarcan.odea.preferences.AccountPreferences
import io.github.nizarcan.odea.util.Logger
import java.util.concurrent.ConcurrentHashMap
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
	private val audiobookDao: AudiobookDao,
	private val accountPreferences: AccountPreferences
) {
	private val syncedPlaylistsLock = Any()

	private val dbChunkSize = 500 // should be enough

	private companion object {
		const val SYNC_CONCURRENCY = 20
		const val SERVER_PAGE_SIZE = 500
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

	/**
	 * Only playlists the server reports as changed are fetched, unless [refetchPlaylists] says
	 * otherwise once the library is done.
	 */
	suspend fun syncEverything(
		refetchPlaylists: () -> Boolean = { false },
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

			validSongIds += syncPlaylistSongs(playlists, refetchPlaylists()) { localProgress ->
				progressCallback(0.75f + 0.25f * localProgress, R.string.info_syncing_playlists)
			}.getOrThrow()

			albumDao.deleteObsoleteAlbums(validAlbumIds)
			songDao.deleteObsoleteSongs(validSongIds)

			progressCallback(1.0f, R.string.info_syncing_finished)
		}
	}

	suspend fun syncLibrarySongs(
		onProgress: suspend (Float, Int) -> Unit = { _, _ -> }
	): Result<Pair<Set<String>, Set<String>>> = runDbOp {
		onProgress(0.0f, R.string.info_syncing_albums)
		val summaries = fetchAlbumSummaries()
		if (summaries.isEmpty()) return@runDbOp emptySet<String>() to emptySet()

		onProgress(0.1f, R.string.info_syncing_albums)
		val bulkSongIds = sessionManager.bulkSongs?.let { syncSongsInBulk(it, summaries, onProgress) }

		val (validAlbumIds, validSongIds) = if (bulkSongIds == null) {
			syncAlbumsIndividually(summaries.keys, summaries, onProgress)
		} else {
			// a library that changes between pages can shift songs past the offset, and albums past
			// the summaries, so anything that does not add up is fetched on its own
			val incompleteAlbumIds = bulkSongIds.keys - summaries.keys +
				summaries.values
					.filter { bulkSongIds[it.id].orEmpty().size < it.songCount.coerceAtLeast(1) }
					.map { it.id }
			val refetched = syncAlbumsIndividually(incompleteAlbumIds, summaries)

			val completeSongIds = bulkSongIds - incompleteAlbumIds
			(completeSongIds.keys + refetched.first) to
				(completeSongIds.values.flatten() + refetched.second).toSet()
		}

		Logger.i(
			"DbRepository",
			"- Sync result: ${validAlbumIds.size} albums, ${validSongIds.size} songs"
		)

		// series descriptions and progress are not part of the album payload
		if (sessionManager.audiobooks != null) {
			runCatching { syncSeries() }
		}
		if (sessionManager.progress != null) {
			runCatching { progressRepository.refreshFromServer() }
		}

		onProgress(1.0f, R.string.info_syncing_saved)
		validAlbumIds to validSongIds
	}

	private suspend fun fetchAlbumSummaries(): Map<String, DomainAlbum> {
		val summaries = LinkedHashMap<String, DomainAlbum>()
		var offset = 0
		while (true) {
			val batch = sessionManager.api.getAlbums(
				DomainAlbumListType.AlphabeticalByName,
				SERVER_PAGE_SIZE,
				offset
			)
			batch.associateByTo(summaries) { it.id }
			if (batch.size < SERVER_PAGE_SIZE) return summaries
			offset += SERVER_PAGE_SIZE
		}
	}

	/**
	 * Returns the fetched song ids by album, or `null` when the songs have to be fetched per album.
	 */
	private suspend fun syncSongsInBulk(
		server: BulkSongServer,
		summaries: Map<String, DomainAlbum>,
		onProgress: suspend (Float, Int) -> Unit
	): Map<String, Set<String>>? {
		val albums = summaries.mapValues { (_, summary) -> summary.toEntity() }
		val expectedSongs = albums.values.sumOf { it.songCount }
		val fetchedSongIds = mutableSetOf<String>()
		val songIdsByAlbum = mutableMapOf<String, MutableSet<String>>()
		var storedSongs = 0
		var offset = 0

		while (true) {
			val page = try {
				server.getSongs(SERVER_PAGE_SIZE, offset)
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				Logger.w("DbRepository", "could not fetch songs in bulk, fetching them per album", e)
				return null
			}

			val newSongs = page.filter { fetchedSongIds.add(it.id) }
			if (newSongs.isEmpty()) break
			if (offset == 0) {
				albums.values.chunked(dbChunkSize).forEach { albumDao.insertAlbums(it) }
			}

			val songEntities = newSongs.mapNotNull { song ->
				val albumId = song.albumId ?: return@mapNotNull null
				songIdsByAlbum.getOrPut(albumId, ::mutableSetOf).add(song.id)
				albums[albumId]?.let { song.toEntityOf(it) }
			}
			songDao.insertSongs(songEntities)
			offset += page.size

			val fetched = fetchedSongIds.size
			onProgress(
				0.1f + 0.8f * (fetched.toFloat() / expectedSongs.coerceAtLeast(fetched)),
				R.string.info_syncing_albums
			)

			storedSongs += songEntities.size
			// a short page below the expected total may just be a server with a lower page limit
			val isLastPage = page.size < SERVER_PAGE_SIZE && fetched >= expectedSongs
			if (expectedSongs > 0 && (isLastPage || storedSongs >= expectedSongs)) break
		}

		return songIdsByAlbum.takeIf { it.isNotEmpty() }
	}

	private fun DomainSong.toEntityOf(album: AlbumEntity): SongEntity = toEntity(
		artistIdOverride = album.artistId.takeIf { artistId.isBlank() && it.isNotBlank() },
		artistNameOverride = album.artistName
			.takeIf { artistName.isNullOrBlank() && !it.isNullOrBlank() }
	)

	private suspend fun syncAlbumsIndividually(
		albumIds: Set<String>,
		summaries: Map<String, DomainAlbum>,
		onProgress: suspend (Float, Int) -> Unit = { _, _ -> }
	): Pair<Set<String>, Set<String>> {
		if (albumIds.isEmpty()) return emptySet<String>() to emptySet()

		val totalAlbums = albumIds.size
		val completedAlbums = AtomicInt(0)
		val audiobookSync = sessionManager.audiobooks != null

		val allValidAlbumIds = mutableSetOf<String>()
		val allValidSongIds = mutableSetOf<String>()
		val absGenreCounts = if (audiobookSync) mutableMapOf<String, Int>() else null

		val undecodableAlbumIds = ConcurrentHashMap.newKeySet<String>()

		val albumIdChannel = Channel<String>(capacity = Channel.UNLIMITED)
		albumIds.forEach { albumIdChannel.trySend(it) }
		albumIdChannel.close()

		val albumChannel = Channel<DomainAlbum>(capacity = 100)
		val progressLock = Any()
		var lastReportedProgress = 0.1f
		var lastReportedAtMs = 0L

		coroutineScope {
			launch(Dispatchers.IO) {
				val workerCount = minOf(SYNC_CONCURRENCY, totalAlbums)
				List(workerCount) {
					launch {
						for (albumId in albumIdChannel) {
							try {
								val album = sessionManager.api.getAlbum(albumId)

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
								val albumName = summaries[albumId]?.name
								if (e is SerializationException) {
									undecodableAlbumIds.add(albumId)
									Logger.e(
										"DbRepository",
										"could not deserialize album $albumId ($albumName); skipping it",
										e
									)
								} else if (e.message != null && e.message!!.contains("DATA_NOT_FOUND")) {
									Logger.e(
										"DbRepository",
										"album with id $albumId ($albumName) not found; skipping it",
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

					albumBatch.clear()
					songBatch.clear()
					metadataBatch.clear()
					seriesAlbumIdsToClear.clear()
					seriesById.clear()
					seriesRefBatch.clear()
				}

				for (album in albumChannel) {
					val summary = summaries[album.id]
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
						val songEntity = song.toEntityOf(albumEntity)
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

		// skipped albums still exist on the server, so their local copy must survive the cleanup
		undecodableAlbumIds.forEach { albumId ->
			allValidAlbumIds.add(albumId)
			songDao.getSongsByAlbumId(albumId).mapTo(allValidSongIds) { it.songId }
		}

		return allValidAlbumIds to allValidSongIds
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
		updateSyncedPlaylists { synced -> synced.filterKeys { it in validPlaylistIds } }

		Logger.i("DbRepository", "- Playlist sync result: ${playlistEntities.size} playlists found")

		playlistEntities
	}

	/**
	 * Stores the songs of every playlist that is not complete and up to date yet. Returns the song
	 * ids of all [playlists], including the ones that were not fetched.
	 */
	suspend fun syncPlaylistSongs(
		playlists: List<PlaylistEntity>,
		refetchAll: Boolean = false,
		onProgress: suspend (Float) -> Unit = {}
	): Result<Set<String>> = runDbOp {
		val synced = if (refetchAll) emptyMap() else accountPreferences.syncedPlaylists
		val fetched = ConcurrentHashMap<String, SyncedPlaylist>()
		val completed = AtomicInt(0)
		val requestLimit = Semaphore(SYNC_CONCURRENCY)

		try {
			coroutineScope {
				playlists.map { playlist ->
					async {
						requestLimit.withPermit {
							val songIds = upToDateSongIds(playlist, synced[playlist.playlistId])
								?: fetchPlaylistSongs(playlist.playlistId, fetched::put)
							onProgress(completed.incrementAndGet().toFloat() / playlists.size)
							songIds
						}
					}
				}.awaitAll().flatMapTo(HashSet()) { it }
			}
		} finally {
			updateSyncedPlaylists { it + fetched }
		}
	}

	private suspend fun upToDateSongIds(
		playlist: PlaylistEntity,
		synced: SyncedPlaylist?
	): Collection<String>? {
		val isCurrent = synced != null &&
			playlist.reportsChanges() &&
			playlist.modifiedAt == synced.modifiedAt &&
			playlist.songCount == synced.songCount
		if (!isCurrent) return null

		return playlistDao.getPlaylistSongIds(playlist.playlistId)
			.takeIf { it.size == synced.storedSongs }
	}

	/**
	 * Smart playlists, recognizable by their expiry, are only evaluated once they are fetched, and
	 * servers without a modification date report the epoch.
	 */
	private fun PlaylistEntity.reportsChanges() =
		validUntil == null && modifiedAt.toEpochMilliseconds() > 0

	private fun updateSyncedPlaylists(
		transform: (Map<String, SyncedPlaylist>) -> Map<String, SyncedPlaylist>
	) = synchronized(syncedPlaylistsLock) {
		val current = accountPreferences.syncedPlaylists
		val updated = transform(current)
		if (updated != current) accountPreferences.syncedPlaylists = updated
	}

	suspend fun savePlaylistSongs(playlist: DomainPlaylist) {
		storePlaylistSongs(playlist)
		updateSyncedPlaylists { it + (playlist.id to playlist.toSyncedPlaylist()) }
	}

	private fun DomainPlaylist.toSyncedPlaylist() =
		SyncedPlaylist(modifiedAt = modifiedAt, songCount = songCount, storedSongs = songs.size)

	private suspend fun storePlaylistSongs(playlist: DomainPlaylist): Set<String> {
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

	private suspend fun fetchPlaylistSongs(
		playlistId: String,
		onStored: (String, SyncedPlaylist) -> Unit
	): Collection<String> {
		val playlist = try {
			sessionManager.api.getPlaylist(playlistId)
		} catch (e: Exception) {
			if (e is SerializationException) {
				Logger.e(
					"DbRepository",
					"could not deserialize playlist $playlistId; skipping it",
					e
				)
				return playlistDao.getPlaylistSongIds(playlistId)
			} else {
				throw e
			}
		}
		return storePlaylistSongs(playlist)
			.also { onStored(playlistId, playlist.toSyncedPlaylist()) }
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
		val artistInfo = sessionManager.metadataCache.get(MetadataCache.Kind.ArtistInfo, artistId) {
			sessionManager.api.getArtistInfo(artistId)
		}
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
