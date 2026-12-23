/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.subsonic.mapper

import dev.zt64.subsonic.api.model.Genre as ApiGenre
import io.github.nizarcan.odea.database.entity.GenreEntity
import io.github.nizarcan.odea.database.mapper.toDomainModel

fun ApiGenre.toEntity() = GenreEntity(
	genreName = name,
	albumCount = albumCount,
	songCount = songCount
)

fun ApiGenre.toDomainModel() = toEntity().toDomainModel()
