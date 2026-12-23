/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer.impl.cache

import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.cache.CacheDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import io.github.nizarcan.odea.BuildConfig
import io.github.nizarcan.odea.domain.manager.session.DownloadManager
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.connectivity.ConnectivityManager
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.util.Logger
import java.io.File

@OptIn(UnstableApi::class)
class OdeaDataSource(
	private val downloadManager: DownloadManager,
	private val sessionManager: SessionManager,
	private val streamCacheManager: StreamCacheManager,
	private val preferenceManager: PreferenceManager,
	private val connectivityManager: ConnectivityManager,
	private val upstreamFactory: DataSource.Factory,
	private val sharedCacheDataSourceFactory: Lazy<CacheDataSource.Factory>
) : BaseDataSource(true) {
	val ttlLruCache
		get() = sessionManager.ttlLruCache

	class OdeaDataSourceFactory(
		private val downloadManager: DownloadManager,
		private val sessionManager: SessionManager,
		private val streamCacheManager: StreamCacheManager,
		private val preferenceManager: PreferenceManager,
		private val connectivityManager: ConnectivityManager,
		private val upstreamFactoryProvider: () -> DataSource.Factory
	) : DataSource.Factory {
		private val upstreamFactory = DataSource.Factory { upstreamFactoryProvider().createDataSource() }
		private val cacheDataSourceFactory = lazy {
			CacheDataSource.Factory()
				.setCache(streamCacheManager.cache)
				.setUpstreamDataSourceFactory(upstreamFactory)
				.setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
		}

		override fun createDataSource(): DataSource {
			return OdeaDataSource(
				downloadManager,
				sessionManager,
				streamCacheManager,
				preferenceManager,
				connectivityManager,
				upstreamFactory,
				cacheDataSourceFactory
			)
		}
	}

	companion object {
		const val ODEA_SCHEME = "odea"
		const val ODEA_SONG_HOST = "song"
		const val ARTWORK_SIZE = 512
		const val HQ_ARTWORK_SIZE = 1024
		const val PARAM_TRANSCODE = "transcode"
		const val PARAM_TIME_OFFSET = "timeOffset"
		private const val TAG = "OdeaDataSource"

		fun String.buildSongUri(): Uri {
			return "$ODEA_SCHEME://$ODEA_SONG_HOST/$this".toUri()
		}

		fun String.buildCoverUri(size: Int = ARTWORK_SIZE): Uri {
			return "content://${BuildConfig.APPLICATION_ID}.cover-art/$this".toUri()
				.buildUpon()
				.appendQueryParameter("size", size.toString())
				.build()
		}

		fun getCurrentQuality(preferenceManager: PreferenceManager, connectivityManager: ConnectivityManager): Pair<Int, String?> {
			if (preferenceManager.isAdvancedTranscodingActive) {
				return preferenceManager.customMaxBitrate to
					preferenceManager.customFormat.trim().takeIf { it.isNotEmpty() }
			}

			val quality = if (connectivityManager.isMetered.value) {
				preferenceManager.streamingQualityCellular
			} else {
				preferenceManager.streamingQualityWifi
			}
			return quality.bitrate to quality.container
		}
	}

	private var wrappedDataSource: DataSource? = null
	private var currentUri: Uri? = null
	private var songId: String? = null
	private var isTransferStarted = false

	override fun open(dataSpec: DataSpec): Long {
		transferInitializing(dataSpec)
		val uri = dataSpec.uri
		currentUri = uri

		songId = if (uri.scheme == ODEA_SCHEME && uri.host == ODEA_SONG_HOST) {
			uri.lastPathSegment
		} else {
			null
		}

		// set by TranscodeDataSource for streams that must be requested with a time offset
		val isTranscode = uri.getQueryParameter(PARAM_TRANSCODE) == "1"
		val timeOffsetSeconds = uri.getQueryParameter(PARAM_TIME_OFFSET)?.toIntOrNull()

		var cacheKey: String? = null

		val targetUri = songId?.let { id ->
			val inMemoryPath = downloadManager.downloadedSongs.value[id]
			if (inMemoryPath != null) {
				Uri.fromFile(File(inMemoryPath))
			} else {
				val (bitrateKbps, format) = getCurrentQuality(preferenceManager, connectivityManager)
				if (!isTranscode) {
					cacheKey = streamCacheManager.keyFor(id, bitrateKbps, format)
				}
				val streamCacheKey = "$id|$bitrateKbps|${format.orEmpty()}"
				val cachedUrl = ttlLruCache.get(streamCacheKey)
				if (cachedUrl != null) {
					cachedUrl.toUri().withTimeOffset(timeOffsetSeconds)
				} else {
					runBlocking {
						val localPath = downloadManager.getDownloadedFilePath(id)
						if (localPath != null) {
							cacheKey = null
							Uri.fromFile(File(localPath))
						} else {
							resolveStreamUrl(id, bitrateKbps, format, streamCacheKey)
								.withTimeOffset(timeOffsetSeconds)
						}
					}
				}
			}
		} ?: uri

		val resolvedDataSpecBuilder = dataSpec.buildUpon().setUri(targetUri)
		if (cacheKey != null) {
			resolvedDataSpecBuilder
				.setKey(cacheKey)
				.setFlags(dataSpec.flags and DataSpec.FLAG_DONT_CACHE_IF_LENGTH_UNKNOWN.inv())
		}
		val resolvedDataSpec = resolvedDataSpecBuilder.build()

		val source = when {
			targetUri.scheme == "file" || targetUri.scheme == "content" -> FileDataSource()
			cacheKey != null -> sharedCacheDataSourceFactory.value.createDataSource()
			else -> upstreamFactory.createDataSource()
		}

		wrappedDataSource = source as DataSource?
		val length = source.open(resolvedDataSpec)
		transferStarted(dataSpec)
		isTransferStarted = true
		return length
	}

	override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
		val bytesRead = wrappedDataSource?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
		if (bytesRead > 0) {
			bytesTransferred(bytesRead)
		}
		return bytesRead
	}

	override fun getUri(): Uri? {
		return wrappedDataSource?.uri ?: currentUri
	}

	override fun getResponseHeaders(): Map<String, List<String>> {
		return wrappedDataSource?.responseHeaders ?: emptyMap()
	}

	override fun close() {
		wrappedDataSource?.close()
		wrappedDataSource = null
		currentUri = null
		songId = null
		if (isTransferStarted) {
			isTransferStarted = false
			transferEnded()
		}
	}

	private suspend fun resolveStreamUrl(
		id: String,
		bitrateKbps: Int,
		format: String?,
		cacheKey: String
	): Uri {
		val cachedStreamUrl = ttlLruCache.get(cacheKey)

		if (cachedStreamUrl != null) {
			return cachedStreamUrl.toUri()
		}

		val streamUrl = try {
			sessionManager.api.getPlaybackStreamUrl(id, bitrateKbps, format)
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			Logger.w(TAG, "stream url resolution failed for $id, skipping transcode decisions", e)
			sessionManager.api.getPlaybackStreamUrl(id, bitrateKbps, format, true)
		}

		ttlLruCache.put(cacheKey, streamUrl)
		return streamUrl.toUri()
	}

	private fun Uri.withTimeOffset(seconds: Int?): Uri {
		return if (seconds == null || seconds <= 0) {
			this
		} else {
			buildUpon().appendQueryParameter(PARAM_TIME_OFFSET, seconds.toString()).build()
		}
	}
}
