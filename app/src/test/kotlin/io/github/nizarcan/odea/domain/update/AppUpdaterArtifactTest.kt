/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUpdaterArtifactTest {
	private fun asset(name: String) = AppRelease.Asset(
		name = name,
		downloadUrl = "https://example.invalid/$name"
	)

	@Test
	fun selectsOnlyTheOdeaApkAsset() {
		val release = AppRelease(
			tag = "v1.0.0",
			url = "https://github.com/nizarcan/odea-mobile/releases/tag/v1.0.0",
			assets = listOf(
				asset("OtherPlayer.apk"),
				asset("OtherPlayer.fdroid.apk"),
				asset("Odea.fdroid.apk"),
				asset("Odea.apk")
			)
		)

		assertEquals("Odea.apk", AppUpdater.APK_ASSET_NAME)
		assertEquals("Odea.apk", release.apk?.name)
	}

	@Test
	fun rejectsReleasesThatOnlyOfferAnotherAppsApk() {
		val release = AppRelease(
			tag = "v1.0.0",
			url = "https://github.com/nizarcan/other-player/releases/tag/v1.0.0",
			assets = listOf(
				asset("OtherPlayer.apk"),
				asset("OtherPlayer.fdroid.apk")
			)
		)

		assertNull(release.apk)
	}
}
