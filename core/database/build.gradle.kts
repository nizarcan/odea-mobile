/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

plugins {
	alias(libs.plugins.odea.library)
	alias(libs.plugins.kotlin.serialization)
	alias(libs.plugins.ksp)
	alias(libs.plugins.androidx.room3)
}

android {
	namespace = "io.github.nizarcan.odea.core.database"
}

room3 {
	schemaDirectory("$projectDir/schemas")
}

dependencies {
	api(project(":core:model"))
	implementation(project(":core:common"))

	api(libs.androidx.room3.runtime)
	api(libs.androidx.paging.common)
	implementation(libs.androidx.room3.paging)
	implementation(libs.kotlinx.coroutines.core)
	implementation(libs.kotlinx.serialization.json)

	ksp(libs.androidx.room3.compiler)
}
