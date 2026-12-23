/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.icons.outlined

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import io.github.nizarcan.odea.icons.Icons

val Icons.Outlined.Home: ImageVector
	get() {
		if (_Home != null) {
			return _Home!!
		}
		_Home = ImageVector.Builder(
			name = "Outlined.Home",
			defaultWidth = 24.dp,
			defaultHeight = 24.dp,
			viewportWidth = 24f,
			viewportHeight = 24f
		).apply {
			addPath(
				pathData = PathParser().parsePathString("M6 19h3v-6h6v6h3v-9l-6-4.5L6 10zm-2 2V9l8-6l8 6v12h-7v-6h-2v6zm8-8.75").toNodes(),
				fill = SolidColor(Color(0xFFE3E3E3))
			)
		}.build()

		return _Home!!
	}

@Suppress("ObjectPropertyName")
private var _Home: ImageVector? = null
