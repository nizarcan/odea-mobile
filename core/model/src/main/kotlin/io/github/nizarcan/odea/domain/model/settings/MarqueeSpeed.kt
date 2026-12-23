/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model.settings

enum class MarqueeSpeed(val value: Int) {
	Disabled(0),
	Slow(6000),
	Medium(4000),
	Fast(1000)
}
