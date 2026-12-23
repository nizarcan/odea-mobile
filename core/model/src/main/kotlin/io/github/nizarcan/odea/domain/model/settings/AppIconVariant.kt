/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model.settings

enum class AppIconVariant(
	val activityName: String,
	val designer: String
) {
	Default("MainActivityDefault", designer = "Nizar Can"),
	Inverted("MainActivityInverted", designer = "Nizar Can"),
	Jam("MainActivityJam", designer = "Nizar Can")
}
