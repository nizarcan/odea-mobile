/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.playlist.component

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import kotlinx.collections.immutable.toImmutableList
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.model.DomainFilter
import io.github.nizarcan.odea.domain.model.DomainPlaylistListType
import io.github.nizarcan.odea.domain.model.settings.ListViewMode
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.outlined.Sort
import io.github.nizarcan.odea.ui.component.layout.TopBarButton
import io.github.nizarcan.odea.ui.component.sheet.SortSheet

@Composable
fun PlaylistListScreenSortButton(
	nested: Boolean,
	selectedSorting: DomainPlaylistListType,
	onSetSorting: (DomainPlaylistListType) -> Unit,
	selectedReversed: Boolean,
	onSetReversed: (Boolean) -> Unit,
	selectedViewMode: ListViewMode,
	onSetViewMode: (ListViewMode) -> Unit,
	selectedFilters: Set<DomainFilter>,
	onToggleFilter: (DomainFilter) -> Unit
) {
	val entries = remember { DomainPlaylistListType.entries.toImmutableList() }
	var expanded by remember { mutableStateOf(false) }
	if (!nested) {
		IconButton(onClick = {
			expanded = true
		}) {
			Icon(
				imageVector = Icons.Outlined.Sort,
				contentDescription = null
			)
		}
	} else {
		TopBarButton(onClick = { expanded = true }) {
			Icon(
				imageVector = Icons.Outlined.Sort,
				contentDescription = null
			)
		}
	}
	if (expanded) {
		SortSheet(
			entries = entries,
			selectedSorting = selectedSorting,
			selectedReversed = selectedReversed,
			label = {
				stringResource(
					when (it) {
						DomainPlaylistListType.Name -> R.string.option_sort_playlist_by_name
						DomainPlaylistListType.DateAdded -> R.string.option_sort_playlist_date_added
						DomainPlaylistListType.Duration -> R.string.option_sort_playlist_duration
						DomainPlaylistListType.Random -> R.string.option_sort_random
					}
				)
			},
			onSetSorting = onSetSorting,
			onSetReversed = onSetReversed,
			onDismissRequest = { expanded = false },
			selectedViewMode = selectedViewMode,
			onSetViewMode = onSetViewMode,
			selectedFilters = selectedFilters,
			onToggleFilter = onToggleFilter
		)
	}
}
