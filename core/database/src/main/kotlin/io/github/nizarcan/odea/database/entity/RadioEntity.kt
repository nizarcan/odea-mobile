/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.entity

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity
data class RadioEntity(
	@PrimaryKey val radioId: String,
	val coverArtId: String?,
	val name: String,
	val streamUrl: String,
	val homepageUrl: String? = null
)
