/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.getByType
import io.github.nizarcan.odea.configureCompose

class ApplicationComposeConventionPlugin: Plugin<Project> {
	override fun apply(target: Project) {
		with(target) {
			apply(plugin = "com.android.application")
			apply(plugin = "org.jetbrains.kotlin.plugin.compose")

			val extension = extensions.getByType<ApplicationExtension>()
			configureCompose(extension)
		}
	}
}
