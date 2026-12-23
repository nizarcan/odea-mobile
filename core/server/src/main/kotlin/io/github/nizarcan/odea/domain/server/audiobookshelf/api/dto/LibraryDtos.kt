/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class AbsLibrariesResponse(
	val libraries: List<AbsLibrary> = emptyList()
)

@Serializable
internal data class AbsLibrary(
	val id: String? = null,
	val name: String? = null,
	val mediaType: String? = null
)

@Serializable
internal data class AbsFilterDataResponse(
	val genres: List<String> = emptyList(),
	val tags: List<String> = emptyList(),
	val authors: List<AbsAuthorRef> = emptyList(),
	val narrators: List<String> = emptyList(),
	val bookCount: Int? = null
)
