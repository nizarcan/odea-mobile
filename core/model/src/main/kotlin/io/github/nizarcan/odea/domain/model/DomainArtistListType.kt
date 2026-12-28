/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model

import androidx.compose.runtime.Immutable

@Immutable
// persisted by ordinal: append new entries at the end
enum class DomainArtistListType {
	AlphabeticalByName,
	Random,
	Recent
}
