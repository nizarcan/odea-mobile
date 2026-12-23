/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model

import androidx.compose.runtime.Immutable

@Immutable
data class DomainArtistInfo(
	val musicBrainzId: String?,
	val biography: String?,
	val smallImageUrl: String?,
	val mediumImageUrl: String?,
	val largeImageUrl: String?,
	val lastFmUrl: String?,
	val similarArtists: List<DomainArtist>
)
