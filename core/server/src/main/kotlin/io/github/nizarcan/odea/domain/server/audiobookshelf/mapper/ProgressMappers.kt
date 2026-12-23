/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf.mapper

import io.github.nizarcan.odea.domain.model.DomainBookProgress
import io.github.nizarcan.odea.domain.server.audiobookshelf.api.dto.AbsMediaProgress
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal fun AbsMediaProgress.toDomainProgress(): DomainBookProgress? {
	val albumId = libraryItemId?.takeIf { it.isNotBlank() } ?: return null
	val bookDuration = duration?.seconds ?: Duration.ZERO
	val position = currentTime?.seconds ?: Duration.ZERO
	val ratio = progress?.toFloat()
		?: if (bookDuration > Duration.ZERO) (position / bookDuration).toFloat() else 0f

	return DomainBookProgress(
		albumId = albumId,
		currentTime = position,
		duration = bookDuration,
		progress = ratio.coerceIn(0f, 1f),
		isFinished = isFinished == true,
		lastUpdate = Instant.fromEpochMilliseconds(lastUpdate ?: 0L)
	)
}
