/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.component.layout

import androidx.compose.ui.graphics.vector.ImageVector
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.filled.Download
import io.github.nizarcan.odea.icons.filled.Home
import io.github.nizarcan.odea.icons.filled.LibraryBooks
import io.github.nizarcan.odea.icons.outlined.Download
import io.github.nizarcan.odea.icons.outlined.Home
import io.github.nizarcan.odea.icons.outlined.LibraryBooks
import io.github.nizarcan.odea.ui.navigation.Screen

internal data class ShellTab(
	val destination: Screen,
	val iconFilled: ImageVector,
	val iconOutlined: ImageVector,
	val label: Int
)

internal val audiobookTabs: List<ShellTab> = listOf(
	ShellTab(
		destination = Screen.AudiobookHome(),
		iconFilled = Icons.Filled.Home,
		iconOutlined = Icons.Outlined.Home,
		label = R.string.title_home
	),
	ShellTab(
		destination = Screen.AudiobookLibrary(),
		iconFilled = Icons.Filled.LibraryBooks,
		iconOutlined = Icons.Outlined.LibraryBooks,
		label = R.string.title_library
	),
	ShellTab(
		destination = Screen.AudiobookDownloads(),
		iconFilled = Icons.Filled.Download,
		iconOutlined = Icons.Outlined.Download,
		label = R.string.title_downloads
	)
)
