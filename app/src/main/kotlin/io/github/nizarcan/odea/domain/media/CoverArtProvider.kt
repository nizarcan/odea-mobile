/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.media

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import io.github.nizarcan.odea.domain.accounts.AccountSessions
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.domain.manager.runtime.StorageManager
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import java.io.File

class CoverArtProvider : ContentProvider(), KoinComponent {
	// a ContentProvider cannot take constructor dependencies; resolve the current account's
	// scoped image stack when a request comes in
	private val sessions: AccountSessions by inject()
	private val accountStore: AccountStore by inject()

	override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
		require(mode == "r") { "Cover art is read-only" }
		val coverId = uri.pathSegments.singleOrNull()
			?: error("Invalid cover art URI")

		// Fast path: serve locally downloaded cover art directly without decoding/re-encoding
		val session = sessions.current.value
		val localFile = runCatching {
			session.scope.get<StorageManager>().getCoverArtFile(coverId)
		}.getOrNull()
		if (localFile != null) {
			return ParcelFileDescriptor.open(localFile, ParcelFileDescriptor.MODE_READ_ONLY)
		}

		val file = renderCover(coverId, uri.artworkSize())
		return try {
			ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
		} finally {
			file.delete()
		}
	}

	private fun Uri.artworkSize(): Int = getQueryParameter("size")
		?.toIntOrNull()
		?.coerceIn(MIN_ARTWORK_SIZE, MAX_ARTWORK_SIZE)
		?: DEFAULT_ARTWORK_SIZE

	private fun renderCover(coverId: String, size: Int): File = runBlocking(Dispatchers.IO) {
		val context = requireNotNull(context)
		val session = sessions.current.value
		val imageLoader = session.scope.get<ImageLoader>()
		val sessionManager = session.scope.get<SessionManager>()
		val cacheKey = accountStore.coverCacheKey(session.accountId, coverId)
		val request = ImageRequest.Builder(context)
			.data(sessionManager.getCoverArtUrl(coverId))
			.memoryCacheKey(cacheKey)
			.diskCacheKey(cacheKey)
			.size(size)
			.allowHardware(false)
			.build()

		val bitmap = checkNotNull(imageLoader.execute(request).image?.toBitmap()) {
			"Could not load cover art $coverId"
		}

		val quality =
			if (size > DEFAULT_ARTWORK_SIZE) HIGH_ARTWORK_QUALITY else DEFAULT_ARTWORK_QUALITY

		val file = File.createTempFile("cover-", ".jpg", context.cacheDir)
		try {
			file.outputStream().use { output ->
				check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) {
					"Could not encode cover art $coverId"
				}
			}
			file
		} catch (e: Exception) {
			file.delete()
			throw e
		}
	}

	override fun onCreate() = true
	override fun getType(uri: Uri) = "image/*"
	override fun query(
		uri: Uri,
		projection: Array<out String>?,
		selection: String?,
		selectionArgs: Array<out String>?,
		sortOrder: String?
	): Cursor? = null
	override fun insert(uri: Uri, values: ContentValues?) = null
	override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
	override fun update(
		uri: Uri,
		values: ContentValues?,
		selection: String?,
		selectionArgs: Array<out String>?
	) = 0

	private companion object {
		const val DEFAULT_ARTWORK_SIZE = 512
		const val MIN_ARTWORK_SIZE = 128
		const val MAX_ARTWORK_SIZE = 1024
		const val DEFAULT_ARTWORK_QUALITY = 80
		const val HIGH_ARTWORK_QUALITY = 90
	}
}
