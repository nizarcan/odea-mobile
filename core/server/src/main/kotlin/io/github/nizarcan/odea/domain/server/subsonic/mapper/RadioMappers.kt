/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.subsonic.mapper

import dev.zt64.subsonic.api.model.InternetRadioStation as ApiRadio
import io.github.nizarcan.odea.database.entity.RadioEntity
import io.github.nizarcan.odea.database.mapper.toDomainModel

fun ApiRadio.toEntity() = RadioEntity(
	radioId = id,
	coverArtId = coverArtId,
	name = name,
	streamUrl = streamUrl,
	homepageUrl = homepageUrl
)

fun ApiRadio.toDomainModel() = toEntity().toDomainModel()
