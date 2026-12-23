/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.icons.filled

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import io.github.nizarcan.odea.icons.Icons

val Icons.Filled.Home: ImageVector
	get() {
		if (_Home != null) {
			return _Home!!
		}
		_Home = ImageVector.Builder(
			name = "Filled.Home",
			defaultWidth = 24.dp,
			defaultHeight = 24.dp,
			viewportWidth = 24f,
			viewportHeight = 24f
		).apply {
			addPath(
				pathData = PathParser().parsePathString("M4 21V9l8-6l8 6v12h-6v-7h-4v7z").toNodes(),
				fill = SolidColor(Color(0xFFE3E3E3))
			)
		}.build()

		return _Home!!
	}

@Suppress("ObjectPropertyName")
private var _Home: ImageVector? = null
