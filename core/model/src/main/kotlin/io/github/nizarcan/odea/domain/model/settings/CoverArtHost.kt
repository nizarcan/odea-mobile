/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model.settings

import kotlinx.serialization.Serializable

@Serializable
enum class CoverArtHost(val displayName: String, val needsApiKey: Boolean = false) {
	Catbox("Catbox"),
	Litterbox("Litterbox"),
	FreeImageHost("FreeImageHost"),
	ImgBB("ImgBB", true)
}
