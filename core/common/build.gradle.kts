/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

plugins {
	alias(libs.plugins.odea.library)
}

android {
	namespace = "io.github.nizarcan.odea.core.common"
}

dependencies {
	implementation(libs.androidx.annotation)
}
