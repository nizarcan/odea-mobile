/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.relation

import androidx.room3.Embedded
import io.github.nizarcan.odea.database.entity.GenreEntity

data class GenreWithCovers(
	@Embedded val genre: GenreEntity,
	val firstCoverArtId: String?,
	val secondCoverArtId: String?
)
