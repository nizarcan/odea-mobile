/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.nizarcan.odea.domain.manager.ui.AppIconManager
import io.github.nizarcan.odea.domain.model.settings.AppIconVariant
import io.github.nizarcan.odea.preferences.PreferenceManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

@RunWith(AndroidJUnit4::class)
class LauncherIconTest {
	@Test
	fun originalIconPreferenceOrdinalsAreStable() {
		assertEquals(
			listOf(AppIconVariant.Default, AppIconVariant.Inverted, AppIconVariant.Jam),
			AppIconVariant.entries.take(3)
		)
		assertEquals(39, AppIconVariant.Blueprint.ordinal)
	}

	@Test
	fun pickerShowsBlueprintThirdAndKeepsOtherIconsInOrder() {
		val order = AppIconVariant.displayOrder
		assertEquals(AppIconVariant.Blueprint, order[2])
		assertEquals(AppIconVariant.entries - AppIconVariant.Blueprint, order - AppIconVariant.Blueprint)
	}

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
		val previews = mutableMapOf<AppIconVariant, Bitmap>()

		fun preview(variant: AppIconVariant): Bitmap {
			val bitmap = icons.getIcon(variant, 144).asAndroidBitmap()
			assertEquals("${variant.name} preview width", 144, bitmap.width)
			assertEquals("${variant.name} preview height", 144, bitmap.height)
			val pixels = IntArray(bitmap.width * bitmap.height)
			bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
			assertTrue("${variant.name} preview is blank", pixels.any { it != 0 })
			return bitmap
		}

		fun assertIconDrawable(variant: AppIconVariant, resId: Int) {
			val drawable = context.getDrawable(resId)
			assertNotNull("${variant.name} icon drawable is missing", drawable)
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
				assertTrue(
					"${variant.name} icon is not adaptive",
					drawable is AdaptiveIconDrawable
				)
				val adaptive = drawable as AdaptiveIconDrawable
				assertNotNull("${variant.name} adaptive background missing", adaptive.background)
				assertNotNull("${variant.name} adaptive foreground missing", adaptive.foreground)
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
					assertNotNull("${variant.name} monochrome layer missing", adaptive.monochrome)
				}
			}
		}

		try {
			for (variant in AppIconVariant.entries) {
				val bitmap = preview(variant)
				for ((other, previous) in previews) {
					assertFalse("$other and $variant previews are identical", bitmap.sameAs(previous))
				}
				previews[variant] = bitmap

				instrumentation.runOnMainSync { icons.setVariant(variant) }
				val activity = context.packageManager.queryIntentActivities(intent, 0).single().activityInfo
				assertEquals("${context.packageName}.${variant.activityName}", activity.name)
				assertEquals(MainActivity::class.java.name, activity.targetActivity)
				assertEquals(variant, preferences.appIconVariant)

				val expected = if (variant == AppIconVariant.Default) {
					"ic_launcher"
				} else {
					"ic_launcher_${variant.name.lowercase()}"
				}
				val entry = context.resources.getResourceEntryName(activity.icon)
				assertEquals(expected, entry.removeSuffix("_round"))
				assertIconDrawable(variant, activity.icon)
			}

			assertEquals(AppIconVariant.entries.size, previews.size)
		} finally {
			instrumentation.runOnMainSync { icons.setVariant(original) }
		}
	}
}
