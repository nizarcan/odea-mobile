/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nizarcan.odea.domain.manager.ui.AppIconManager
import io.github.nizarcan.odea.domain.model.settings.AppIconVariant
import io.github.nizarcan.odea.preferences.PreferenceManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

@RunWith(AndroidJUnit4::class)
class LauncherIconTest {
	@Test
	fun everyIconExposesOneLauncherForTheInstalledPackage() {
		val instrumentation = InstrumentationRegistry.getInstrumentation()
		val context = instrumentation.targetContext
		val koin = GlobalContext.get()
		val icons = koin.get<AppIconManager>()
		val preferences = koin.get<PreferenceManager>()
		val original = preferences.appIconVariant
		val intent = Intent(Intent.ACTION_MAIN)
			.addCategory(Intent.CATEGORY_LAUNCHER)
			.setPackage(context.packageName)
		val resources = mapOf(
			AppIconVariant.Default to R.mipmap.ic_launcher,
			AppIconVariant.Inverted to R.mipmap.ic_launcher_inverted,
			AppIconVariant.Jam to R.mipmap.ic_launcher_jam
		)

		try {
			for (variant in AppIconVariant.entries) {
				instrumentation.runOnMainSync { icons.setVariant(variant) }
				val activity = context.packageManager.queryIntentActivities(intent, 0).single().activityInfo
				assertEquals("${context.packageName}.${variant.activityName}", activity.name)
				assertEquals(MainActivity::class.java.name, activity.targetActivity)
				assertEquals(resources.getValue(variant), activity.icon)
				assertEquals(variant, preferences.appIconVariant)
			}
		} finally {
			instrumentation.runOnMainSync { icons.setVariant(original) }
		}
	}
}
