/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model.settings

enum class CoverArtQuality(
	val value: Int
) {
	Low(512),
	Medium(1024),
	High(4096)
}
