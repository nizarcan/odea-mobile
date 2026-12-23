/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.widgets.nowplaying

import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.state.updateAppWidgetState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Base receiver class which widgets' receivers will inherit from. Used with `NowPlayingWidget`
 */
abstract class NowPlayingReceiver : GlanceAppWidgetReceiver() {

	abstract val widgetClass: Class<out NowPlayingWidget>

	override val glanceAppWidget: GlanceAppWidget by lazy {
		widgetClass.getDeclaredConstructor().newInstance()
	}

	override fun onReceive(context: Context, intent: Intent) {
		super.onReceive(context, intent)

		if (intent.action != "${context.packageName}.NOW_PLAYING_UPDATED") {
			return
		}

		val isPlaying = intent.getBooleanExtra("isPlaying", false)
		val title = intent.getStringExtra("title") ?: ""
		val artist = intent.getStringExtra("artist") ?: ""
		val artUrl = intent.getStringExtra("artUrl")

		val pendingResult = goAsync()

		widgetUpdateScope.launch {
			try {
				val glanceIds = GlanceAppWidgetManager(context).getGlanceIds(widgetClass)
				glanceIds.forEach { id ->
					updateAppWidgetState(context, id) { prefs ->
						prefs[NowPlayingKeys.isPlaying] = isPlaying
						prefs[NowPlayingKeys.titleKey] = title
						prefs[NowPlayingKeys.artistKey] = artist
						prefs[NowPlayingKeys.artUrlKey] = artUrl ?: ""
					}
					glanceAppWidget.update(context, id)
				}
			} finally {
				runCatching { pendingResult.finish() }
			}
		}
	}

	private companion object {
		val widgetUpdateScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
	}
}
