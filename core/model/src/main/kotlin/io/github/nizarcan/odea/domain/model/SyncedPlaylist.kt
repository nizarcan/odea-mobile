/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * The version of a playlist whose songs were last stored completely. The server's song count is
 * kept apart from the stored one because it can include songs the server does not return.
 */
@Serializable
data class SyncedPlaylist(
	val modifiedAt: Instant,
	val songCount: Int,
	val storedSongs: Int
)
