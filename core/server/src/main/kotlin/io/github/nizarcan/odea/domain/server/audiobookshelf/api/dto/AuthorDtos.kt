/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class AbsAuthorRef(
	val id: String? = null,
	val name: String? = null
)

@Serializable
internal data class AbsAuthorsResponse(
	val authors: List<AbsAuthor> = emptyList()
)

@Serializable
internal data class AbsAuthor(
	val id: String? = null,
	val name: String? = null,
	val description: String? = null,
	val imagePath: String? = null,
	val asin: String? = null,
	val libraryId: String? = null,
	val addedAt: Long? = null,
	val updatedAt: Long? = null,
	val numBooks: Int? = null,
	val libraryItems: List<AbsLibraryItem> = emptyList()
)
