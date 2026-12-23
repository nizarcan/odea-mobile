/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf

/**
 * Odea song ids for Audiobookshelf combine the library item (book) id with the audio file/track
 * `ino` using `~`: `<itemId>~<ino>`. `~` is an unreserved URI character, so it survives the
 * `odea://song/<id>` round-trip in `OdeaDataSource` (which reads `Uri.lastPathSegment`).
 */
internal data class AbsSongId(
	val itemId: String,
	val ino: String
)

internal const val SONG_ID_SEPARATOR = '~'

internal const val AUTHOR_COVER_PREFIX = "author_"

internal fun buildSongId(itemId: String, ino: String): String = "$itemId$SONG_ID_SEPARATOR$ino"

internal fun parseSongId(id: String): AbsSongId? {
	val separatorIndex = id.lastIndexOf(SONG_ID_SEPARATOR)
	if (separatorIndex <= 0 || separatorIndex == id.lastIndex) return null

	return AbsSongId(
		itemId = id.substring(0, separatorIndex),
		ino = id.substring(separatorIndex + 1)
	)
}

/**
 * Author images are not library items, so their cover ids are prefixed to let the cover URL builders
 * tell them apart from book covers.
 */
internal fun authorCoverId(authorId: String): String = AUTHOR_COVER_PREFIX + authorId

internal fun parseAuthorCoverId(coverId: String): String? {
	if (!coverId.startsWith(AUTHOR_COVER_PREFIX)) return null
	return coverId.removePrefix(AUTHOR_COVER_PREFIX).takeIf { it.isNotBlank() }
}
