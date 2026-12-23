/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.query

import androidx.room3.RoomRawQuery
import io.github.nizarcan.odea.domain.model.DomainFilter
import io.github.nizarcan.odea.domain.model.DomainPlaylistListType

fun DomainPlaylistListType.toSqlQuery(
	reversed: Boolean = false,
	filters: Set<DomainFilter> = emptySet(),
	idsOnly: Boolean = false,
	owner: String? = null
): RoomRawQuery {
	val whereClauses = mutableListOf<String>()
	val args = mutableListOf<Any>()

	if (filters.contains(DomainFilter.Downloaded)) {
		whereClauses.add(
			"EXISTS (SELECT 1 FROM PlaylistSongCrossRef ref WHERE ref.playlistId = PlaylistEntity.playlistId) " +
				"AND NOT EXISTS (" +
				"SELECT 1 FROM PlaylistSongCrossRef ref " +
				"WHERE ref.playlistId = PlaylistEntity.playlistId " +
				"AND ref.songId NOT IN (SELECT songId FROM DownloadEntity WHERE status = 'DOWNLOADED')" +
				")",
		)
	}

	if (owner != null) {
		whereClauses.add("(owner IS NULL OR owner = ? COLLATE NOCASE)")
		args.add(owner)
	}

	val whereSql = if (whereClauses.isNotEmpty()) {
		" WHERE " + whereClauses.joinToString(" AND ")
	} else {
		""
	}

	if (idsOnly) {
		val sql = "SELECT playlistId FROM PlaylistEntity$whereSql"
		return createRoomRawQuery(sql, args)
	}

	var orderBy = when (this) {
		DomainPlaylistListType.Name -> "name COLLATE NOCASE ASC"
		DomainPlaylistListType.DateAdded -> "createdAt DESC"
		DomainPlaylistListType.Duration -> "duration DESC"
		DomainPlaylistListType.Random -> "RANDOM()"
	}

	if (reversed && (this != DomainPlaylistListType.Random)) {
		orderBy = orderBy.reverseOrder()
	}

	val sql = "SELECT * FROM PlaylistEntity$whereSql ORDER BY $orderBy"

	return createRoomRawQuery(sql, args)
}
