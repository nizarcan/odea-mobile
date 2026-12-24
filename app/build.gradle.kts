/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

plugins {
	alias(libs.plugins.odea.application)
	alias(libs.plugins.odea.application.compose)
	alias(libs.plugins.kotlin.serialization)
}

configurations.configureEach {
	// remove material 2
	exclude(group = "org.jetbrains.compose.material", module = "material")
	exclude(group = "androidx.compose.material", module = "material")
	// cache SNAPSHOT dependencies for less time, default 24h
	resolutionStrategy.cacheChangingModulesFor(1, "hours")

	if (name.endsWith("UnitTestRuntimeClasspath")) {
		exclude(group = "androidx.sqlite", module = "sqlite-bundled-android")
		exclude(group = "androidx.sqlite", module = "sqlite-android")
		exclude(group = "androidx.room3", module = "room3-runtime-android")
	}
}

val includeGitInfo = providers.gradleProperty("includeGitInfo")
	.map(String::toBoolean)
	.orElse(providers.environmentVariable("CI").map { true })
	.getOrElse(false)

android {
	namespace = "io.github.nizarcan.odea"

	buildFeatures {
		resValues = true
		buildConfig = true
	}

	androidResources {
		generateLocaleConfig = true
	}

	testOptions {
		unitTests.isReturnDefaultValues = true
	}

	lint {
		// TODO: remove lint disable
		// lint false-positives on the widget receivers in :core:widgets (they do extend BroadcastReceiver)
		disable += "Instantiatable"
		// Locales are translated incrementally and missing strings fall back to the default English resources.
		warning += "MissingTranslation"
	}

	defaultConfig {
		applicationId = "io.github.nizarcan.odea"
		targetSdk = libs.versions.android.targetSdk.get().toInt()
		testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
		versionCode = 10
		versionName = "v0.3.3"
	}

	signingConfigs {
		create("release") {
			keyAlias = System.getenv("SIGNING_KEY_ALIAS")
			keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
			storeFile = System.getenv("SIGNING_STORE_FILE")?.let(::File)
			storePassword = System.getenv("SIGNING_STORE_PASSWORD")
		}
	}

	buildTypes {
		release {
			optimization.enable = true
			signingConfig = signingConfigs.findByName("release")?.takeIf { it.storeFile != null }
			proguardFiles(
				getDefaultProguardFile("proguard-android-optimize.txt"),
				"proguard-rules.pro"
			)
			ndk {
				abiFilters.addAll(listOf("arm64-v8a", "armeabi-v7a"))
			}
		}

		debug {
			applicationIdSuffix = ".debug"
			resValue("string", "app_name", "Odea (Dev)")
			ndk {
				abiFilters.addAll(listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86"))
			}
		}
	}

	defaultConfig {
		fun String?.wrapString(): String = this?.let {
			val escaped = it
				.removeSuffix("\n")
				.replace("\\", "\\\\")
				.replace("\n", "\\n")
				.replace("\"", "\\\"")
			"\"$escaped\""
		} ?: "null"

		fun git(vararg args: String): String? = if (!includeGitInfo) {
			null
		} else {
			runCatching {
				providers.exec {
					commandLine("git", *args)
				}.standardOutput.asText.get().takeIf { it.isNotBlank() }
			}.getOrNull()
		}

		val commitHash = git("rev-parse", "HEAD")
		val commitMessage = git("log", "-1", "--pretty=%B")
		val commitAuthor = git("log", "-1", "--pretty=%an")
		val commitBranchName = git("branch", "--show-current")

		buildConfigField("String", "GIT_COMMIT_HASH", commitHash?.wrapString() ?: "\"unknown\"")
		buildConfigField("String", "GIT_COMMIT_MESSAGE", commitMessage?.wrapString() ?: "\"unknown\"")
		buildConfigField("String", "GIT_COMMIT_AUTHOR", commitAuthor?.wrapString() ?: "\"unknown\"")
		buildConfigField("String", "GIT_BRANCH_NAME", commitBranchName?.wrapString() ?: "\"unknown\"")
	}

	flavorDimensions += "version"
	productFlavors {
		create("default") {
			dimension = "version"
			isDefault = true
			buildConfigField("boolean", "FDROID", "false")
		}
		create("fdroid") {
			dimension = "version"
			description = "removes Discord RPC and update checker features"
			buildConfigField("boolean", "FDROID", "true")
		}
	}

	packaging {
		resources {
			excludes += "/okhttp3/**"
			excludes += "/*.properties"
			excludes += "/org/antlr/**"
			excludes += "/com/android/tools/smali/**"
			excludes += "/org/eclipse/jgit/**"
			excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
			excludes += "/org/bouncycastle/**"
			excludes += "/META-INF/{AL2.0,LGPL2.1}"
		}
	}

	dependenciesInfo {
		includeInApk = false
		includeInBundle = false
	}
}

androidComponents {
	onVariants { variant ->
		variant.outputs.forEach { output ->
			output.outputFileName = if (variant.flavorName == "fdroid") {
				"Odea.fdroid.apk"
			} else {
				"Odea.apk"
			}
		}
	}
	onVariants(selector().withBuildType("release")) {
		it.packaging.resources.excludes.apply {
			add("/**/*.version")
			add("/kotlin-tooling-metadata.json")
			add("/DebugProbesKt.bin")
			add("/**/*.kotlin_builtins")
		}
	}
}

dependencies {
	implementation(project(":core:common"))
	implementation(project(":core:database"))
	implementation(project(":core:designsystem"))
	implementation(project(":core:icons"))
	implementation(project(":core:model"))
	implementation(project(":core:preferences"))
	implementation(project(":core:server"))
	implementation(project(":core:widgets"))

	// Compose
	implementation(libs.compose.runtime)
	implementation(libs.compose.foundation)
	implementation(libs.compose.ui)
	implementation(libs.compose.material3)
	implementation(libs.compose.material3.adaptive.nav)
	implementation(libs.compose.material3.windowSize)

	// Androidx
	implementation(libs.androidx.activity.compose)
	implementation(libs.androidx.appcompat)
	implementation(libs.androidx.lifecycle.viewmodel)
	implementation(libs.androidx.lifecycle.runtime)
	implementation(libs.androidx.lifecycle.process)
	implementation(libs.androidx.datastore.preferences)
	implementation(libs.androidx.animation.graphics)
	implementation(libs.androidx.sqlite.bundled)
	implementation(libs.androidx.room3.runtime)
	implementation(libs.androidx.navigation3.ui)
	implementation(libs.androidx.media3.exoplayer)
	implementation(libs.androidx.media3.session)
	implementation(libs.androidx.media3.datasource.okhttp)
	implementation(libs.androidx.media3.decoder.ffmpeg)
	implementation(libs.androidx.annotation)
	implementation(libs.androidx.recyclerview)
	implementation(libs.androidx.browser)
	implementation(libs.androidx.work.runtime.ktx)
	implementation(libs.androidx.profileinstaller)

	// Kotlinx
	implementation(libs.kotlinx.datetime)
	implementation(libs.kotlinx.serialization.json)
	implementation(libs.kotlinx.collections.immutable)

	// Networking
	implementation(libs.ktor.client.core)
	implementation(libs.ktor.client.okhttp)
	implementation(libs.ktor.client.contentNegotiation)
	implementation(libs.ktor.serialization.json)
	implementation(libs.coil.compose)
	implementation(libs.coil.network.ktor3)
	implementation(libs.coil.gif)

	// Compose 3rd party
	implementation(libs.kmpalette.core)
	implementation(libs.materialKolor)
	implementation(libs.composePipette)
	implementation(libs.multiplatformSettings)

	// Paging
	implementation(libs.androidx.paging.common)
	implementation(libs.androidx.paging.compose)
	implementation(libs.androidx.room3.paging)

	// Misc
	implementation(libs.koin.core)
	implementation(libs.koin.android)
	implementation(libs.koin.compose)
	implementation(libs.koin.compose.viewmodel)
	implementation(libs.koin.androidx.workmanager)
	implementation(libs.subsonicKotlin)
	implementation(libs.jellyfin.core)
	implementation(libs.jellyfin.model)
	"defaultImplementation"(libs.antisocialcord)
	implementation(libs.cryptohash)
	implementation(libs.mimetypes)
	implementation(libs.kotlinx.coroutines.guava)

	testImplementation(libs.junit)
	testImplementation(libs.kotlin.test.junit)
	testImplementation(libs.kotlinx.coroutines.test)
	testImplementation(libs.ktor.client.mock)
	testImplementation(libs.androidx.sqlite.bundled.jvm)
	testImplementation(libs.androidx.sqlite.jvm)
	testImplementation(libs.androidx.room3.runtime.jvm)

	androidTestImplementation(libs.androidx.test.runner)
	androidTestImplementation(libs.androidx.test.ext.junit)
	androidTestImplementation(libs.androidx.test.core)
	androidTestImplementation(libs.junit)
}
