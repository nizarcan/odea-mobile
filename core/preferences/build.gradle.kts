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
	namespace = "io.github.nizarcan.odea.core.preferences"
}

dependencies {
	api(project(":core:model"))
	implementation(project(":core:common"))

	implementation(libs.compose.runtime)
	implementation(libs.compose.material3)
	implementation(libs.multiplatformSettings)
	implementation(libs.materialKolor)
	implementation(libs.kotlinx.serialization.json)
	implementation(libs.koin.core)
	implementation(libs.koin.compose)
	implementation(libs.koin.android)
}
