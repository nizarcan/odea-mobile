// Copyright (C) 2016 The Android Open Source Project
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//     http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

import androidx.media3.buildlogic.Media3Modules

pluginManagement {
	includeBuild("../../vendor/androidx-media/build-logic-settings")
	includeBuild("../../vendor/androidx-media/build-logic") {
		name = "media3-build-logic"
	}
	repositories {
		google()
		mavenCentral()
		gradlePluginPortal()
	}
}

plugins { id("gradlebuild.media3-settings-logic") }

rootProject.name = "androidx-media"
rootProject.projectDir = file("../../vendor/androidx-media")

// Media3's Robolectric 4.16 references FingerprintManager, removed from the API 37 stubs.
dependencyResolutionManagement.versionCatalogs {
	create("libs") {
		from(files(rootProject.projectDir.resolve("gradle/libs.versions.toml")))
		version("robolectricVersion", "4.18.1")
	}
}

Media3Modules.EXTERNAL_MODULES.forEach { (name, module) ->
	if (module.includeInCompositeBuild) {
		include(":$name")
		project(":$name").projectDir = rootProject.projectDir.resolve(module.directory)
	}
}
