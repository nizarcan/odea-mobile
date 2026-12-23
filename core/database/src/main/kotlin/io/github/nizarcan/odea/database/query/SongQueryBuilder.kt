/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.query

import androidx.room3.RoomRawQuery
import io.github.nizarcan.odea.domain.model.DomainFilter
import io.github.nizarcan.odea.domain.model.DomainSongListType

fun DomainSongListType.toSqlQuery(
	reversed: Boolean = false,
	filters: Set<DomainFilter> = emptySet(),
	idsOnly: Boolean = false
): RoomRawQuery {
	val whereClauses = mutableListOf<String>()
	val args = mutableListOf<Any>()

	when (this) {
		is DomainSongListType.ByArtist -> {
			whereClauses.add("SongEntity.artistId = ?")
			args.add(artistId)
		}

		is DomainSongListType.ByGenre -> {
			whereClauses.add("(SongEntity.genre = ? OR SongEntity.genres LIKE '%' || ? || '%')")
			args.add(genre)
			args.add(genre)
		}

		else -> {}
	}

	if (filters.contains(DomainFilter.Starred)) {
		whereClauses.add("SongEntity.starredAt IS NOT NULL")
	}

	if (filters.contains(DomainFilter.Downloaded)) {
		whereClauses.add(
			"SongEntity.songId IN (SELECT songId FROM DownloadEntity WHERE status = 'DOWNLOADED')",
		)
	}

	val whereSql = if (whereClauses.isNotEmpty()) {
		" WHERE " + whereClauses.joinToString(" AND ")
	} else {
		""
	}

	if (idsOnly) {
		val sql = "SELECT SongEntity.songId FROM SongEntity$whereSql"
		return createRoomRawQuery(sql, args)
	}

	val joinSql = if (this == DomainSongListType.Newest) {
		" LEFT JOIN AlbumEntity ON AlbumEntity.albumId = SongEntity.belongsToAlbumId"
	} else {
		""
	}

	var orderBy = when (this) {
		DomainSongListType.FrequentlyPlayed -> "SongEntity.playCount DESC, LOWER(SongEntity.title) ASC"
		DomainSongListType.Newest -> "AlbumEntity.createdAt DESC, LOWER(SongEntity.title) ASC"
		DomainSongListType.Random -> "RANDOM()"
		DomainSongListType.Rating -> "COALESCE(SongEntity.userRating, 0) DESC, LOWER(SongEntity.title) ASC"
		DomainSongListType.Year -> "COALESCE(SongEntity.year, 0) DESC, LOWER(SongEntity.title) ASC"
		is DomainSongListType.ByArtist -> "SongEntity.playCount DESC, LOWER(SongEntity.title) ASC"
		is DomainSongListType.ByGenre -> "SongEntity.playCount DESC, LOWER(SongEntity.title) ASC"
	}

	if (reversed && (this != DomainSongListType.Random)) {
		orderBy = orderBy.reverseOrder()
	}

	val sql = "SELECT SongEntity.* FROM SongEntity$joinSql$whereSql ORDER BY $orderBy"

	return createRoomRawQuery(sql, args)
}
