/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige, Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer.impl.library

import android.net.Uri
import androidx.core.net.toUri

/**
 * Media ids served to Android Auto. Tab ids are stable across account types (the "albums" tab lists
 * books on an Audiobookshelf account), so a switch only has to refresh their children.
 *
 * Uses its own scheme: `odea://song/...` is already the playback URI of a song.
 */
internal object CarMediaIds {
	private const val SCHEME = "odeacar"

	const val ROOT = "$SCHEME:root"
	const val RECENT = "$SCHEME:recent"
	const val ALBUMS = "$SCHEME:albums"
	const val ARTISTS = "$SCHEME:artists"
	const val ACCOUNTS = "$SCHEME:accounts"
	const val PLAYLISTS = "$SCHEME:playlists"
	const val RADIOS = "$SCHEME:radios"
	const val SERIES = "$SCHEME:series"

	val TABS = listOf(RECENT, ALBUMS, ARTISTS, ACCOUNTS)

	private const val ACCOUNT_SEPARATOR = "@"

	/**
	 * The id of a tab for one account. Android Auto remembers the selected tab by id; giving every
	 * account its own tab ids makes it fall back to the first tab (Recent / Continue) after a
	 * switch instead of staying on Accounts.
	 */
	fun tab(base: String, accountId: String?): String =
		"$base$ACCOUNT_SEPARATOR${accountId.orEmpty()}"

	/** The base node of an account specific tab id ([RECENT], ...), or [id] itself. */
	fun node(id: String): String {
		val base = id.substringBefore(ACCOUNT_SEPARATOR)
		return if (base != id && base in TABS) base else id
	}

	const val SONG = "song"
	const val ALBUM = "album"
	const val ARTIST = "artist"
	const val PLAYLIST = "playlist"
	const val RADIO = "radio"
	const val BOOK = "book"
	const val SERIES_ITEM = "series"
	const val ACCOUNT = "account"

	private val TYPES = setOf(SONG, ALBUM, ARTIST, PLAYLIST, RADIO, BOOK, SERIES_ITEM, ACCOUNT)

	fun item(
		type: String,
		id: String,
		albumId: String? = null,
		playlistId: String? = null,
		position: Int? = null
	): String = Uri.Builder()
		.scheme(SCHEME)
		.authority(type)
		.appendPath(id)
		.apply {
			albumId?.let { appendQueryParameter("album", it) }
			playlistId?.let { appendQueryParameter("playlist", it) }
			position?.let { appendQueryParameter("position", it.toString()) }
		}
		.build()
		.toString()

	fun parse(id: String): Item? {
		val uri = id.toUri()
		if (uri.scheme != SCHEME || uri.pathSegments.size != 1) return null
		val type = uri.authority?.takeIf { it in TYPES } ?: return null
		return Item(
			type,
			uri.pathSegments.single(),
			uri.getQueryParameter("album"),
			uri.getQueryParameter("playlist"),
			uri.getQueryParameter("position")?.toIntOrNull()?.takeIf { it >= 0 }
		)
	}

	data class Item(
		val type: String,
		val id: String,
		val albumId: String?,
		val playlistId: String? = null,
		val position: Int? = null
	)
}

/** Legacy car browsers may request Int.MAX_VALUE items; never multiply page sizes as Ints. */
internal fun <T> List<T>.carPage(page: Int, pageSize: Int): List<T> {
	require(page >= 0 && pageSize > 0)
	val start = page.toLong() * pageSize
	if (start >= size) return emptyList()
	return subList(start.toInt(), minOf(start + pageSize, size.toLong()).toInt())
}
