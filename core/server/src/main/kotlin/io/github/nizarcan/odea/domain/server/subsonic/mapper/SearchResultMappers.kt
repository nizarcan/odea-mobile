/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.subsonic.mapper

import dev.zt64.subsonic.api.model.SearchResult as ApiSearchResult
import io.github.nizarcan.odea.domain.model.DomainSearchResult

fun ApiSearchResult.toDomainModel() = DomainSearchResult(
	albums = albums.map { it.toDomainModel() },
	artists = artists.map { it.toDomainModel() },
	songs = songs.map { it.toDomainModel() }
)
