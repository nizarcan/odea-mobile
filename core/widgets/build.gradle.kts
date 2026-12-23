/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

plugins {
	alias(libs.plugins.odea.library)
	alias(libs.plugins.odea.library.compose)
}

android {
	namespace = "io.github.nizarcan.odea.core.widgets"
}

dependencies {
	implementation(libs.androidx.glance.appwidget)
	implementation(libs.androidx.glance.material3)
	implementation(libs.coil.compose)
}
