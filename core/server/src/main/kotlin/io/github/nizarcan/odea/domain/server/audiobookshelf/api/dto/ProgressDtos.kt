/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class AbsMediaProgress(
	val id: String? = null,
	val libraryItemId: String? = null,
	val duration: Double? = null,
	val currentTime: Double? = null,
	val progress: Double? = null,
	val isFinished: Boolean? = null,
	val lastUpdate: Long? = null,
	val startedAt: Long? = null,
	val finishedAt: Long? = null,
	val hideFromContinueListening: Boolean? = null
)

@Serializable
internal data class AbsProgressUpdateRequest(
	val currentTime: Double,
	val duration: Double,
	val progress: Double,
	val isFinished: Boolean
)

@Serializable
internal data class AbsDeviceInfo(
	val clientName: String,
	val clientVersion: String,
	val deviceId: String,
	val manufacturer: String? = null,
	val model: String? = null
)

@Serializable
internal data class AbsPlaySessionRequest(
	val deviceInfo: AbsDeviceInfo,
	val forceDirectPlay: Boolean = true,
	val forceTranscode: Boolean = false,
	val supportedMimeTypes: List<String> = DEFAULT_MIME_TYPES,
	val mediaPlayer: String = "exoplayer"
) {
	companion object {
		val DEFAULT_MIME_TYPES = listOf(
			"audio/mpeg",
			"audio/mp4",
			"audio/aac",
			"audio/ogg",
			"audio/opus",
			"audio/flac",
			"audio/wav"
		)
	}
}

@Serializable
internal data class AbsPlaySessionResponse(
	val id: String? = null,
	val currentTime: Double? = null,
	val duration: Double? = null,
	val libraryItemId: String? = null
)

@Serializable
internal data class AbsSessionSyncRequest(
	val currentTime: Double,
	val timeListened: Double,
	val duration: Double
)

@Serializable
internal data class AbsSessionCloseRequest(
	val currentTime: Double,
	val timeListened: Double
)
