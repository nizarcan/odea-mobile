/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.entity

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
	indices = [
		Index(value = ["status", "songId"])
	]
)
data class DownloadEntity(
	@PrimaryKey val songId: String,
	val status: DownloadStatus,
	val progress: Float = 0f,
	val filePath: String? = null,
	val fileSize: Long? = null,
	val isOriginal: Boolean? = null,
	val mimeType: String? = null
)

@Serializable
enum class DownloadStatus {
	NOT_DOWNLOADED,
	DOWNLOADING,
	DOWNLOADED,
	FAILED
}
