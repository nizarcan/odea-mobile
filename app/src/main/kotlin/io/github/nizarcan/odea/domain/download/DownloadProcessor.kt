/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.download

import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.plugins.onDownload
import io.ktor.client.request.prepareRequest
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.database.dao.DownloadDao
import io.github.nizarcan.odea.database.dao.LyricDao
import io.github.nizarcan.odea.database.dao.SongDao
import io.github.nizarcan.odea.database.entity.DownloadEntity
import io.github.nizarcan.odea.database.entity.DownloadStatus
import io.github.nizarcan.odea.database.entity.LyricEntity
import io.github.nizarcan.odea.database.mapper.toDomainModel
import io.github.nizarcan.odea.database.mapper.toEntity
import io.github.nizarcan.odea.domain.manager.runtime.StorageManager
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.repository.LyricsRepository
import io.github.nizarcan.odea.preferences.AccountPreferences
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.util.Logger
import io.github.nizarcan.odea.util.network.OdeaDnsResolver
import io.github.nizarcan.odea.util.network.createHttpClientWithPreferences

class DownloadCancelledException : Exception("Download was cancelled")

class DownloadProcessor(
	private val downloadDao: DownloadDao,
	private val albumDao: AlbumDao,
	private val songDao: SongDao,
	private val storageManager: StorageManager,
	private val lyricsRepository: LyricsRepository,
	private val lyricDao: LyricDao,
	private val sessionManager: SessionManager,
	private val preferenceManager: PreferenceManager,
	accountPreferences: AccountPreferences,
	dnsResolver: OdeaDnsResolver
) : AutoCloseable {
	private val client = createHttpClientWithPreferences(accountPreferences, dnsResolver).config {
		HttpResponseValidator {
			validateResponse { response ->
				when (response.status.value) {
					in 400..499 -> throw ClientRequestException(
						response,
						cachedResponseText = response.bodyAsText()
					)

					in 500..599 -> throw ServerResponseException(
						response,
						cachedResponseText = response.bodyAsText()
					)
				}

				val contentType = response.headers["content-type"]
				if (isErrorPayloadContentType(contentType)) {
					sessionManager.api
						.parseResponseError(contentType, response.bodyAsText())
						?.let { throw it }
				}
			}
		}
	}

	private fun isErrorPayloadContentType(contentType: String?): Boolean {
		val normalized = contentType?.lowercase() ?: return false
		return normalized.contains("json") ||
			normalized.contains("xml") ||
			normalized.startsWith("text/")
	}

	suspend fun download(songId: String, onProgress: (suspend (Float) -> Unit)? = null) {
		requireQueued(songId)

		val song = resolveSong(songId)
		val seenCovers = mutableSetOf<String>()

		cacheCoverArt(song.coverArtId, seenCovers)
		cacheAlbumCoverArt(song.albumId, seenCovers)
		cacheLyrics(song.id)
		downloadAudioFile(song, onProgress)
	}

	private suspend fun resolveSong(songId: String): DomainSong {
		songDao.getSongById(songId)?.let { return it.toDomainModel() }

		val remote = sessionManager.api.getSong(songId)
		songDao.insertSong(remote.toEntity())
		return remote
	}

	private suspend fun requireQueued(songId: String) {
		currentCoroutineContext().ensureActive()

		if (downloadDao.getDownloadById(songId)?.status != DownloadStatus.DOWNLOADING) {
			throw DownloadCancelledException()
		}
	}

	private suspend fun cacheCoverArt(coverId: String?, seen: MutableSet<String>) {
		if (coverId == null || !seen.add(coverId)) return
		// shortcut: an existing file wins, so changing cover-art quality only affects future downloads
		if (storageManager.getCoverArtFile(coverId) != null) return

		try {
			Logger.i("DownloadProcessor", "saving cover art for $coverId")
			val bytes = sessionManager.api.getCoverArt(
				coverId,
				size = preferenceManager.coverArtQuality.value.toString()
			)

			if (!storageManager.saveCoverArt(coverId, bytes)) {
				Logger.w("DownloadProcessor", "could not save cover art for $coverId")
			} else {
				Logger.i("DownloadProcessor", "saved cover art for $coverId")
			}
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			Logger.e("DownloadProcessor", "Failed to save cover art for $coverId", e)
		}
	}

	private suspend fun cacheAlbumCoverArt(albumId: String?, seen: MutableSet<String>) {
		if (albumId == null) return

		try {
			val albumCoverId = albumDao.getAlbumEntityById(albumId)?.coverArtId

			if (albumCoverId != null) {
				Logger.i(
					"DownloadProcessor",
					"Found album cover $albumCoverId for album $albumId"
				)
				cacheCoverArt(albumCoverId, seen)
			}
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			Logger.e(
				"DownloadProcessor",
				"Failed to cache album cover art for album $albumId",
				e
			)
		}
	}

	private suspend fun cacheLyrics(songId: String) {
		if (sessionManager.progress != null) return
		Logger.i("DownloadProcessor", "caching lyrics for $songId")
		try {
			val lyricsResult = lyricsRepository.fetchLyrics(songId)
			val rawContent = lyricsResult?.rawContent
			if (rawContent != null) {
				lyricDao.insertLyrics(
					LyricEntity(
						songId = songId,
						rawContent = rawContent,
						providerName = lyricsResult.providerName
					)
				)
				Logger.i("DownloadProcessor", "cached lyrics for $songId")
			}
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			Logger.e("DownloadProcessor", "Failed to cache lyrics for $songId", e)
		}
	}

	private suspend fun downloadAudioFile(
		song: DomainSong,
		onProgress: (suspend (Float) -> Unit)?
	) {
		var lastProgress = -1f
		var lastCheckAtMs = 0L

		val bitrate = if (preferenceManager.isAdvancedDownloadTranscodingActive) {
			preferenceManager.customDownloadMaxBitrate
		} else {
			preferenceManager.downloadQuality.bitrate
		}
		val container = if (preferenceManager.isAdvancedDownloadTranscodingActive) {
			preferenceManager.customDownloadFormat
		} else {
			preferenceManager.downloadQuality.container
		}

		val isOriginal = container.isNullOrBlank() && bitrate <= 0
		val extension = container?.takeIf { it.isNotBlank() } ?: song.fileExtension ?: "bin"
		val finalPath = storageManager.getDownloadPath(
			song.id,
			song.albumId ?: song.id,
			extension
		)
		val tempPath = storageManager.getTempDownloadPath(finalPath)

		storageManager.deleteTempFile(finalPath)

		val request = client.prepareRequest(
			sessionManager.api.getPlaybackStreamUrl(
				id = song.id,
				bitrateKbps = bitrate,
				format = container?.takeIf { it.isNotBlank() },
				skipTranscodeDecisions = true
			)
		) {
			method = HttpMethod.Get
			onDownload { bytesSentTotal, contentLength ->
				val progress = contentLength
					?.takeIf { it > 0L }
					?.let { (bytesSentTotal.toDouble() / it).toFloat().coerceIn(0f, 1f) }
					?: 0f

				val nowMs = android.os.SystemClock.elapsedRealtime()
				val progressMoved = progress - lastProgress >= 0.02f || progress == 1f
				val intervalElapsed = nowMs - lastCheckAtMs >= PROGRESS_CHECK_INTERVAL_MS

				if (progressMoved && intervalElapsed || progress == 1f) {
					lastProgress = progress
					lastCheckAtMs = nowMs
					requireQueued(song.id)
					onProgress?.invoke(progress)
				}
			}
		}

		try {
			var mimeType = song.mimeType
			request.execute { response ->
				mimeType = response.headers[HttpHeaders.ContentType] ?: mimeType
				Logger.i("DownloadProcessor", "writing download for ${song.id}")
				storageManager.saveFile(tempPath, response.bodyAsChannel())
				Logger.i("DownloadProcessor", "wrote download for ${song.id}")
			}

			requireQueued(song.id)

			if (!storageManager.commitFile(tempPath, finalPath)) {
				throw IllegalStateException("Could not move download into place for ${song.id}")
			}

			downloadDao.insertDownload(
				DownloadEntity(
					song.id,
					DownloadStatus.DOWNLOADED,
					1f,
					finalPath,
					storageManager.getFileSize(finalPath),
					isOriginal,
					mimeType
				)
			)
		} catch (e: Exception) {
			storageManager.deleteTempFile(finalPath)
			throw e
		}
	}

	override fun close() {
		runCatching { client.close() }
	}

	private companion object {
		const val PROGRESS_CHECK_INTERVAL_MS = 250L
	}
}
