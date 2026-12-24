/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import io.github.nizarcan.odea.domain.model.settings.AppIconVariant
import io.github.nizarcan.odea.preferences.PreferenceManager

class AppIconManager(
	private val context: Context,
	private val preferenceManager: PreferenceManager
) {
	private val iconResources by lazy {
		context.packageManager.getPackageInfo(
			context.packageName,
			PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS
		).activities.orEmpty().associate { it.name to it.icon }
	}

	private fun component(variant: AppIconVariant) =
		ComponentName(context.packageName, "${context.packageName}.${variant.activityName}")

	fun setVariant(newVariant: AppIconVariant) {
		val manager = context.packageManager
		val launcher = Intent(Intent.ACTION_MAIN)
			.addCategory(Intent.CATEGORY_LAUNCHER)
			.setPackage(context.packageName)
		val active = manager.queryIntentActivities(launcher, 0).map { it.activityInfo.name }
		val next = component(newVariant)
		val previous = AppIconVariant.entries.map(::component)
			.filter { it != next && it.className in active }

		val flags = PackageManager.DONT_KILL_APP
		val enable = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
		val disable = PackageManager.COMPONENT_ENABLED_STATE_DISABLED
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			manager.setComponentEnabledSettings(
				listOf(PackageManager.ComponentEnabledSetting(next, enable, flags)) +
					previous.map { PackageManager.ComponentEnabledSetting(it, disable, flags) }
			)
		} else {
			manager.setComponentEnabledSetting(next, enable, flags)
			previous.forEach { manager.setComponentEnabledSetting(it, disable, flags) }
		}
		preferenceManager.appIconVariant = newVariant
	}

	fun getIcon(variant: AppIconVariant, sizePx: Int): ImageBitmap {
		val resource = iconResources.getValue(component(variant).className)
		val drawable = requireNotNull(context.getDrawable(resource))
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || drawable !is AdaptiveIconDrawable) {
			return drawable.toBitmap(sizePx, sizePx).asImageBitmap()
		}
		// Only the middle 72 dp of the 108 dp canvas is visible. Drawing the layers skips the system mask.
		val inset = sizePx / 4
		return createBitmap(sizePx, sizePx).applyCanvas {
			for (layer in listOfNotNull(drawable.background, drawable.foreground)) {
				layer.setBounds(-inset, -inset, sizePx + inset, sizePx + inset)
				layer.draw(this)
			}
		}.asImageBitmap()
	}
}
