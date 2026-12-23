/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database

import androidx.room3.ColumnTypeConverter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import io.github.nizarcan.odea.domain.model.DomainChapter
import io.github.nizarcan.odea.domain.model.DomainContributor
import io.github.nizarcan.odea.domain.model.DomainExplicitStatus
import io.github.nizarcan.odea.domain.model.DomainReplayGain
import io.github.nizarcan.odea.domain.model.DomainSongArtist
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

class Converters {
	// Duration
	@ColumnTypeConverter
	fun fromDuration(duration: Duration?): Long? {
		return duration?.inWholeMilliseconds
	}

	@ColumnTypeConverter
	fun toDuration(millis: Long?): Duration? {
		return millis?.milliseconds
	}

	// Instant
	@ColumnTypeConverter
	fun fromInstant(instant: Instant?): Long? {
		return instant?.toEpochMilliseconds()
	}

	@ColumnTypeConverter
	fun toInstant(millis: Long?): Instant? {
		return millis?.let { Instant.fromEpochMilliseconds(it) }
	}

	// List<String>
	@ColumnTypeConverter
	fun fromStringList(list: List<String>?): String? {
		return list?.joinToString(separator = "||")
	}

	@ColumnTypeConverter
	fun toStringList(data: String?): List<String>? {
		return data?.split("||")?.filter { it.isNotEmpty() }
	}

	// List<Contributor>
	@ColumnTypeConverter
	fun fromContributorList(list: List<DomainContributor>?): String? {
		return list?.joinToString(separator = ";") { c ->
			"${c.role}^${c.subRole ?: ""}^${c.artistId}^${c.artistName}"
		}
	}

	@ColumnTypeConverter
	fun toContributorList(data: String?): List<DomainContributor>? {
		if (data.isNullOrEmpty()) return if (data == null) null else emptyList()

		return data.split(";").filter { it.isNotEmpty() }.map { item ->
			val parts = item.split("^")
			DomainContributor(
				role = parts.getOrNull(0)?.ifEmpty { null } ?: "",
				subRole = parts.getOrNull(1)?.ifEmpty { null },
				artistId = parts.getOrNull(2)?.ifEmpty { null } ?: "",
				artistName = parts.getOrNull(3)?.ifEmpty { null } ?: ""
			)
		}
	}

	// List<DomainSongArtist>
	@ColumnTypeConverter
	fun fromDomainSongArtistList(list: List<DomainSongArtist>?): String? {
		return list?.joinToString(separator = ";") { c ->
			"${c.id}^${c.name}"
		}
	}

	@ColumnTypeConverter
	fun toDomainSongArtistList(data: String?): List<DomainSongArtist>? {
		if (data.isNullOrEmpty()) return if (data == null) null else emptyList()

		return data.split(";").filter { it.isNotEmpty() }.map { item ->
			val parts = item.split("^")
			DomainSongArtist(
				id = parts.getOrNull(0)?.ifEmpty { null } ?: "",
				name = parts.getOrNull(1)?.ifEmpty { null } ?: ""
			)
		}
	}

	// ReplayGain
	@ColumnTypeConverter
	fun fromReplayGain(rg: DomainReplayGain?): String? {
		if (rg == null) return null
		return "${rg.albumGain ?: ""},${rg.albumPeak ?: ""},${rg.trackGain ?: ""},${rg.trackPeak ?: ""},${rg.baseGain ?: ""},${rg.fallbackGain ?: ""}"
	}

	@ColumnTypeConverter
	fun toReplayGain(data: String?): DomainReplayGain? {
		if (data.isNullOrEmpty()) return null
		val parts = data.split(",")
		if (parts.size < 6) return null

		return DomainReplayGain(
			albumGain = parts[0].toFloatOrNull(),
			albumPeak = parts[1].toFloatOrNull(),
			trackGain = parts[2].toFloatOrNull(),
			trackPeak = parts[3].toFloatOrNull(),
			baseGain = parts[4].toFloatOrNull(),
			fallbackGain = parts[5].toFloatOrNull()
		)
	}

	// DomainExplicitStatus
	@ColumnTypeConverter
	fun fromExplicitStatus(explicitStatus: DomainExplicitStatus) = explicitStatus.ordinal

	@ColumnTypeConverter
	fun toExplicitStatus(ordinal: Int) =
		DomainExplicitStatus.entries.getOrNull(ordinal) ?: DomainExplicitStatus.Unknown

	// List<DomainChapter>
	private val chaptersJson = Json { ignoreUnknownKeys = true }

	@Serializable
	private data class ChapterRecord(
		val id: Int? = null,
		val title: String,
		val startMs: Long,
		val endMs: Long
	)

	@ColumnTypeConverter
	fun fromChapterList(chapters: List<DomainChapter>?): String? {
		if (chapters == null) return null

		return chaptersJson.encodeToString(
			chapters.map { chapter ->
				ChapterRecord(
					id = chapter.id,
					title = chapter.title,
					startMs = chapter.start.inWholeMilliseconds,
					endMs = chapter.end.inWholeMilliseconds
				)
			}
		)
	}

	@ColumnTypeConverter
	fun toChapterList(data: String?): List<DomainChapter>? {
		if (data.isNullOrBlank()) return null

		return runCatching {
			chaptersJson.decodeFromString<List<ChapterRecord>>(data).map { record ->
				DomainChapter(
					id = record.id,
					title = record.title,
					start = record.startMs.milliseconds,
					end = record.endMs.milliseconds
				)
			}
		}.getOrDefault(emptyList())
	}
}
