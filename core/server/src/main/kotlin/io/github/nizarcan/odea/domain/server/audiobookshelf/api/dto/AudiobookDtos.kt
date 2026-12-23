/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class AbsShelf(
	val id: String? = null,
	val label: String? = null,
	val type: String? = null,
	val entities: List<AbsLibraryItem> = emptyList()
)

@Serializable
internal data class AbsSeriesPage(
	val results: List<AbsSeries> = emptyList(),
	val total: Int = 0,
	val limit: Int = 0,
	val page: Int = 0
)

@Serializable
internal data class AbsSeries(
	val id: String? = null,
	val name: String? = null,
	val description: String? = null,
	val addedAt: Long? = null,
	val books: List<AbsLibraryItem> = emptyList()
)
