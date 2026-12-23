/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlin.time.Duration
import kotlin.time.Instant

/** Audiobook metadata that does not belong on the playback oriented album row. */
@Entity
data class BookMetadataEntity(
	@PrimaryKey val albumId: String,
	val subtitle: String? = null,
	val narrators: List<String> = emptyList(),
	val description: String? = null,
	val publisher: String? = null,
	val language: String? = null,
	val isbn: String? = null,
	val asin: String? = null,
	val explicit: Boolean = false,
	val addedAt: Instant? = null
)

@Entity
data class SeriesEntity(
	@PrimaryKey val seriesId: String,
	val name: String,
	val description: String? = null,
	val addedAt: Instant? = null
)

@Entity(
	primaryKeys = ["albumId", "seriesId"],
	indices = [
		Index(value = ["seriesId"])
	]
)
data class BookSeriesCrossRef(
	val albumId: String,
	val seriesId: String,
	val sequence: String? = null
)

@Entity(
	indices = [
		Index(value = ["isFinished", "lastUpdate"])
	]
)
data class BookProgressEntity(
	@PrimaryKey val albumId: String,
	val currentTime: Duration,
	val duration: Duration,
	val progress: Float,
	val isFinished: Boolean,
	val lastUpdate: Instant,
	val finishedAt: Instant? = null
)
