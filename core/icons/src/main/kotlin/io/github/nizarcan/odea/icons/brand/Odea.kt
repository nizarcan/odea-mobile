/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.icons.brand

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp
import io.github.nizarcan.odea.icons.Icons

private const val RING_PATH = "M38 5.6 A46 46 0 1 0 62 5.6 V26.95 A26 26 0 1 1 38 26.95Z"
private const val NEEDLE_PATH =
	"M45 1 H55 A2 2 0 0 1 57 3 V43 A2 2 0 0 1 55 45 H45 A2 2 0 0 1 43 43 V3 A2 2 0 0 1 45 1Z"

/** The Odea mark: an open dial ring with an angled needle. */
val Icons.Brand.Odea: ImageVector
	get() {
		if (_Odea != null) {
			return _Odea!!
		}
		_Odea = ImageVector.Builder(
			name = "Brand.Odea",
			defaultWidth = 24.dp,
			defaultHeight = 24.dp,
			viewportWidth = 100f,
			viewportHeight = 100f
		).apply {
			group(
				translationX = 13.5f,
				translationY = 13.5f,
				scaleX = 0.73f,
				scaleY = 0.73f
			) {
				group(
					pivotX = 50f,
					pivotY = 50f,
					rotate = 42f
				) {
					addPath(
						pathData = addPathNodes(RING_PATH),
						fill = SolidColor(Color.White)
					)
					addPath(
						pathData = addPathNodes(NEEDLE_PATH),
						fill = SolidColor(Color.White)
					)
				}
			}
		}.build()

		return _Odea!!
	}

@Suppress("ObjectPropertyName")
private var _Odea: ImageVector? = null
