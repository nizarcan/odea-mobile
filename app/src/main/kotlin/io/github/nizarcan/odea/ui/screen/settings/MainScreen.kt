/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.dropUnlessResumed
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.designsystem.theme.defaultFont
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.filled.BottomNavigation
import io.github.nizarcan.odea.icons.filled.Info
import io.github.nizarcan.odea.icons.filled.Palette
import io.github.nizarcan.odea.icons.filled.Play
import io.github.nizarcan.odea.icons.outlined.AccountCircle
import io.github.nizarcan.odea.icons.outlined.ChevronForward
import io.github.nizarcan.odea.icons.outlined.Code
import io.github.nizarcan.odea.icons.outlined.DataTable
import io.github.nizarcan.odea.icons.outlined.Note
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.ui.component.common.SegmentedListItem
import io.github.nizarcan.odea.ui.component.common.SegmentedListItemDefaults
import io.github.nizarcan.odea.ui.component.layout.NestedTopBar
import io.github.nizarcan.odea.ui.navigation.Screen
import io.github.nizarcan.odea.ui.screen.settings.component.SettingsGroup
import io.github.nizarcan.odea.ui.screen.settings.component.SettingsGroupDefaults

@Composable
fun SettingsScreen() {
	Scaffold(
		topBar = { NestedTopBar({ Text(stringResource(R.string.title_settings)) }) }
	) { innerPadding ->
		Column(
			modifier = Modifier
				.padding(innerPadding)
				.verticalScroll(rememberScrollState())
				.padding(horizontal = 16.dp),
			verticalArrangement = Arrangement.spacedBy(SettingsGroupDefaults.GapBetweenGroups)
		) {
			SettingsGroup {
				PageRow(
					destination = Screen.Settings.Appearance,
					icon = Icons.Filled.Palette,
					iconSize = 24.dp,
					title = R.string.title_appearance,
					subtitle = R.string.subtitle_appearance,
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = 7)
				)
				PageRow(
					destination = Screen.Settings.NowPlaying,
					icon = Icons.Filled.Play,
					iconSize = 24.dp,
					title = R.string.title_now_playing,
					subtitle = R.string.subtitle_now_playing,
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 1, count = 7)
				)
				PageRow(
					destination = Screen.Settings.BottomAppBar,
					icon = Icons.Filled.BottomNavigation,
					iconSize = 24.dp,
					title = R.string.title_bottom_app_bar,
					subtitle = R.string.subtitle_bottom_app_bar,
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 2, count = 7)
				)
				PageRow(
					destination = Screen.Settings.Playback,
					icon = Icons.Outlined.Note,
					iconSize = 24.dp,
					title = R.string.title_playback,
					subtitle = R.string.subtitle_playback,
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 3, count = 7)
				)
				PageRow(
					destination = Screen.Settings.DataStorage,
					icon = Icons.Outlined.DataTable,
					iconSize = 24.dp,
					title = R.string.title_data_storage,
					subtitle = R.string.subtitle_data_storage,
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 4, count = 7)
				)
				PageRow(
					destination = Screen.Settings.ConnectionOptions,
					icon = Icons.Outlined.AccountCircle,
					iconSize = 24.dp,
					title = R.string.option_connection_options,
					subtitle = R.string.subtitle_connection_options,
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 5, count = 7)
				)
				PageRow(
					destination = Screen.Settings.Developer,
					icon = Icons.Outlined.Code,
					iconSize = 24.dp,
					title = R.string.title_developer,
					subtitle = R.string.subtitle_developer,
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 6, count = 7)
				)
			}
			SettingsGroup {
				PageRow(
					destination = Screen.Settings.About,
					icon = Icons.Filled.Info,
					title = R.string.title_about,
					subtitle = R.string.subtitle_about
				)
			}
		}
	}
}

@Composable
private fun PageRow(
	destination: Screen? = null,
	icon: ImageVector,
	iconSize: Dp = 22.dp,
	title: Int,
	subtitle: Int,
	shapes: ListItemShapes = SegmentedListItemDefaults.segmentedShapes()
) {
	val backStack = LocalNavStack.current
	val preferenceManager = koinInject<PreferenceManager>()
	SegmentedListItem(
		shapes = shapes,
		onClick = dropUnlessResumed {
			destination?.let { destination ->
				backStack.lastOrNull()?.let {
					if (it is Screen.Settings) {
						if (it !is Screen.Settings.Root) {
							backStack.removeLastOrNull()
						}
						backStack.add(destination)
					}
				}
			}
		},
		contentPadding = PaddingValues(if (preferenceManager.theme.isMaterialLike()) 16.dp else 12.dp)
	) {
		Row(
			horizontalArrangement = Arrangement.spacedBy(12.dp),
			verticalAlignment = Alignment.CenterVertically
		) {
			if (preferenceManager.theme.isMaterialLike()) {
				Column(
					modifier = Modifier
						.size(40.dp)
						.background(MaterialTheme.colorScheme.primary, CircleShape),
					horizontalAlignment = Alignment.CenterHorizontally,
					verticalArrangement = Arrangement.Center
				) {
					Icon(
						imageVector = icon,
						contentDescription = null,
						modifier = Modifier.size(iconSize),
						tint = MaterialTheme.colorScheme.onPrimary
					)
				}
			} else {
				Icon(
					icon,
					contentDescription = null,
					modifier = Modifier
						.padding(start = 8.dp, end = 5.dp)
						.size(22.dp),
					tint = MaterialTheme.colorScheme.primary
				)
			}
			Column(
				Modifier.weight(1f),
				verticalArrangement = Arrangement.spacedBy(1.dp)
			) {
				Text(
					stringResource(title),
					style = MaterialTheme.typography.titleSmall.copy(
						fontFamily = defaultFont(100),
						fontSize = 16.sp,
						lineHeight = 16.sp
					)
				)
				Text(
					stringResource(subtitle),
					style = MaterialTheme.typography.bodyMedium.copy(
						fontFamily = defaultFont(grade = 10),
						lineHeight = 14.sp
					),
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
			if (!preferenceManager.theme.isMaterialLike()) {
				Icon(
					Icons.Outlined.ChevronForward,
					null,
					tint = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
		}
	}
}
