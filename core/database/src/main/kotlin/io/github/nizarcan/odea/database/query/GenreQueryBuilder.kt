/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.query

import androidx.room3.RoomRawQuery

fun toGenreSqlQuery(): RoomRawQuery {
	val sql = """
		SELECT
			g.*,
			covers.firstCoverArtId,
			covers.secondCoverArtId
		FROM GenreEntity g
		INNER JOIN (
			SELECT
				genreName,
				MAX(CASE WHEN rn = 1 THEN coverArtId END) AS firstCoverArtId,
				MAX(CASE WHEN rn = 2 THEN coverArtId END) AS secondCoverArtId
			FROM (
				SELECT
					ge.genreName AS genreName,
					a.coverArtId AS coverArtId,
					CASE
						WHEN a.coverArtId IS NOT NULL THEN
							ROW_NUMBER() OVER (
								PARTITION BY ge.genreName, CASE WHEN a.coverArtId IS NOT NULL THEN 1 ELSE 0 END
								ORDER BY a.albumId
							)
						ELSE 0
					END AS rn
				FROM GenreEntity ge
				INNER JOIN AlbumEntity a
					ON a.genre = ge.genreName
					OR a.genres LIKE '%' || ge.genreName || '%'
			)
			GROUP BY genreName
		) covers ON covers.genreName = g.genreName
		ORDER BY g.albumCount DESC
	""".trimIndent()
	return createRoomRawQuery(sql, emptyList())
}
