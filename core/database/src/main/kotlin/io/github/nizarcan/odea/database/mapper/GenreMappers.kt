/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.mapper

import io.github.nizarcan.odea.database.entity.GenreEntity
import io.github.nizarcan.odea.database.relation.GenreWithCovers
import io.github.nizarcan.odea.domain.model.DomainGenre

fun GenreEntity.toDomainModel(coverArtIds: List<String> = emptyList()) = DomainGenre(
	name = genreName,
	albumCount = albumCount,
	songCount = songCount,
	coverArtIds = coverArtIds
)

fun GenreWithCovers.toDomainModel() = genre.toDomainModel(
	coverArtIds = listOfNotNull(firstCoverArtId, secondCoverArtId)
)

fun DomainGenre.toEntity() = GenreEntity(
    genreName = name,
    albumCount = albumCount,
    songCount = songCount
)
