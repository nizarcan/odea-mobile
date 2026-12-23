/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.subsonic.mapper

import dev.zt64.subsonic.api.model.User as ApiUser
import io.github.nizarcan.odea.domain.model.DomainUser

fun ApiUser.toDomainModel() = DomainUser(
	username = name,
	email = email,
	scrobblingEnabled = scrobblingEnabled,
	roles = roles.map { it.name.lowercase() }.toSet()
)
