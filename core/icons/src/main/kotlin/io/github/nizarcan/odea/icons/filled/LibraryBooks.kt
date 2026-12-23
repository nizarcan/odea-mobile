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

val Icons.Filled.LibraryBooks: ImageVector
	get() {
		if (_LibraryBooks != null) {
			return _LibraryBooks!!
		}
		_LibraryBooks = ImageVector.Builder(
			name = "Filled.LibraryBooks",
			defaultWidth = 24.dp,
			defaultHeight = 24.dp,
			viewportWidth = 24f,
			viewportHeight = 24f
		).apply {
			addPath(
				pathData = PathParser().parsePathString("M10 14h4v-2h-4zm0-3h8V9h-8zm0-3h8V6h-8zM8 18q-.825 0-1.412-.587T6 16V4q0-.825.588-1.412T8 2h12q.825 0 1.413.588T22 4v12q0 .825-.587 1.413T20 18zm-4 4q-.825 0-1.412-.587T2 20V6h2v14h14v2z").toNodes(),
				fill = SolidColor(Color(0xFFE3E3E3))
			)
		}.build()

		return _LibraryBooks!!
	}

@Suppress("ObjectPropertyName")
private var _LibraryBooks: ImageVector? = null
