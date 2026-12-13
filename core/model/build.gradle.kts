/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

plugins {
	alias(libs.plugins.skald.library)
	alias(libs.plugins.skald.library.compose)
	alias(libs.plugins.kotlin.serialization)
}

android {
	namespace = "ncan.skald.core.model"
}

dependencies {
	implementation(project(":core:common"))

	implementation(libs.compose.ui)
	implementation(libs.compose.runtime)
	implementation(libs.compose.foundation)
	implementation(libs.androidx.annotation)
	implementation(libs.kotlinx.serialization.json)
}
