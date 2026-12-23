/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model.settings

import io.github.nizarcan.odea.util.PlatformSupport


enum class ThemeMode {
	System,
	Dark,
	Light;

	companion object {
		fun getDefaultMode(): ThemeMode {
			return if (!PlatformSupport.SUPPORTS_DARK_THEME) {
				Light
			} else {
				System
			}
		}
	}
}
