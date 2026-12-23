/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

plugins {
	alias(libs.plugins.odea.library)
	alias(libs.plugins.kotlin.serialization)
}

android {
	namespace = "io.github.nizarcan.odea.core.server"
}

dependencies {
	api(project(":core:model"))
	implementation(project(":core:common"))
	implementation(project(":core:database"))

	implementation(libs.subsonicKotlin)
	api(libs.jellyfin.core)
	api(libs.jellyfin.model)
	implementation(libs.ktor.client.core)
	implementation(libs.ktor.client.contentNegotiation)
	implementation(libs.ktor.serialization.json)
	implementation(libs.kotlinx.serialization.json)
	implementation(libs.kotlinx.coroutines.core)
	implementation(libs.androidx.media3.common)
	implementation(libs.androidx.media3.decoder.ffmpeg)
	implementation(libs.androidx.annotation)
	implementation(libs.androidx.annotation.experimental)

	testImplementation(libs.junit)
	testImplementation(libs.kotlin.test.junit)
	testImplementation(libs.ktor.client.okhttp)
}

// the live Audiobookshelf tests only run when these env vars are set, make that part of the task inputs
// (the password itself is not tracked, only whether it is present)
tasks.withType<Test>().configureEach {
	inputs.property("absUrl", providers.environmentVariable("ABS_URL").orElse(""))
	inputs.property("absUser", providers.environmentVariable("ABS_USER").orElse(""))
	inputs.property(
		"absPassPresent",
		providers.environmentVariable("ABS_PASS").map { it.isNotEmpty() }.orElse(false)
	)
}
