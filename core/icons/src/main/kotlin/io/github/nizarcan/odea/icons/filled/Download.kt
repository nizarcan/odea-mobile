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

val Icons.Filled.Download: ImageVector
	get() {
		if (_Download != null) {
			return _Download!!
		}
		_Download = ImageVector.Builder(
			name = "Filled.Download",
			defaultWidth = 24.dp,
			defaultHeight = 24.dp,
			viewportWidth = 24f,
			viewportHeight = 24f
		).apply {
			addPath(
				pathData = PathParser().parsePathString("M19 9h-4V3H9v6H5l7 7zM5 18v2h14v-2z").toNodes(),
				fill = SolidColor(Color(0xFFE3E3E3))
			)
		}.build()

		return _Download!!
	}

@Suppress("ObjectPropertyName")
private var _Download: ImageVector? = null
