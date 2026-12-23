/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.widgets.nowplaying

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.currentState
import androidx.glance.state.PreferencesGlanceStateDefinition
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.toBitmap

/**
 * Base widgets class which widgets will inherit from. Used with `NowPlayingReceiver`
 */
abstract class NowPlayingWidget : GlanceAppWidget() {
	override val stateDefinition = PreferencesGlanceStateDefinition

	protected open val artworkSizePx: Int = DEFAULT_ARTWORK_SIZE_PX

	override suspend fun provideGlance(context: Context, id: GlanceId) {
		val initialPrefs = getAppWidgetState(context, stateDefinition, id)
		val initialArtUrl = initialPrefs[NowPlayingKeys.artUrlKey]?.takeIf { it.isNotBlank() }
		val initialBitmap = fetchBitmap(context, initialArtUrl, artworkSizePx)

		provideContent {
			val prefs = currentState<Preferences>()

			val isPlaying = prefs[NowPlayingKeys.isPlaying] ?: false
			val title = prefs[NowPlayingKeys.titleKey]?.takeIf { it.isNotBlank() } ?: "Not Playing"
			val artist = prefs[NowPlayingKeys.artistKey]?.takeIf { it.isNotBlank() } ?: "No Artist"

			GlanceTheme {
				Content(
					context = context,
					isPlaying = isPlaying,
					title = title,
					artist = artist,
					bitmap = initialBitmap
				)
			}
		}
	}

	@Composable
	abstract fun Content(
		context: Context,
		isPlaying: Boolean,
		title: String,
		artist: String,
		bitmap: Bitmap?
	)

	/**
	 * Used to send pause/play/skip events.
	 *
	 * e.g. `.clickable(actionSendBroadcast(createMediaIntent(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)))`
	 */
	protected fun createMediaIntent(context: Context, keyCode: Int) =
		Intent(Intent.ACTION_MEDIA_BUTTON).apply {
			putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
			component = ComponentName(context, "androidx.media3.session.MediaButtonReceiver")
		}

	protected fun launchIntent(context: Context): Intent =
		(context.packageManager.getLaunchIntentForPackage(context.packageName)
			?: Intent().setClassName(context.packageName, "io.github.nizarcan.odea.MainActivity"))
			.apply {
				action = Intent.ACTION_MAIN
				addCategory(Intent.CATEGORY_LAUNCHER)
				addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
			}

	private suspend fun fetchBitmap(context: Context, url: String?, sizePx: Int): Bitmap? {
		if (url.isNullOrBlank()) return null
		val request = ImageRequest.Builder(context)
			.data(url)
			.size(sizePx)
			.allowHardware(false)
			.bitmapConfig(Bitmap.Config.RGB_565)
			.build()
		return (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
	}

	private companion object {
		const val DEFAULT_ARTWORK_SIZE_PX = 256
	}
}
