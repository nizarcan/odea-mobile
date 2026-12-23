/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf

/**
 * Audiobookshelf resizes covers on the fly and caches the result per (item, width, format).
 * Requesting arbitrary widths therefore costs CPU for every new value and can upscale small
 * originals, so all cover requests are mapped onto a few fixed width buckets.
 */
internal object AudiobookshelfCoverArt {
	/** Widths the server is allowed to render, in pixels. */
	val WIDTHS = intArrayOf(256, 512, 1024)

	private const val FALLBACK_WIDTH = 1024
	private val WIDTH_PARAM = Regex("([?&])width=[^&]*")

	/**
	 * Smallest bucket that is at least [sizePx], capped at the largest bucket.
	 */
	fun widthFor(sizePx: Int?): Int {
		if (sizePx == null) return FALLBACK_WIDTH
		return WIDTHS.firstOrNull { sizePx <= it } ?: WIDTHS.last()
	}

	/**
	 * Rewrites a cover URL so it requests [sizePx] through the bucket system, replacing an existing
	 * `width` query parameter instead of appending a duplicate.
	 */
	fun withWidth(url: String, sizePx: Int?): String {
		val width = widthFor(sizePx)

		return if (WIDTH_PARAM.containsMatchIn(url)) {
			WIDTH_PARAM.replace(url, "${'$'}1width=$width")
		} else {
			url + (if (url.contains('?')) "&" else "?") + "width=$width"
		}
	}
}
