/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.component.layout

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalSizeClass
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.model.settings.ListViewMode
import io.github.nizarcan.odea.ui.component.common.CoverArt
import io.github.nizarcan.odea.ui.component.common.ErrorBox
import io.github.nizarcan.odea.ui.core.UiState
import io.github.nizarcan.odea.ui.util.shimmerLoading

@Composable
fun ArtGrid(
	modifier: Modifier = Modifier,
	state: LazyGridState = rememberLazyGridState(),
	contentPadding: PaddingValues,
	horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(12.dp),
	verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
	selectedViewMode: ListViewMode = ListViewMode.Grid,
	columns: GridCells? = null,
	content: LazyGridScope.() -> Unit
) {
	val sizeClass = LocalSizeClass.current
	val preferenceManager = koinInject<PreferenceManager>()
	val artGridItemSize = preferenceManager.artGridItemSize
	val gridColumns = columns ?: if (selectedViewMode == ListViewMode.List) {
		GridCells.Fixed(1)
	} else if (sizeClass.widthSizeClass <= WindowWidthSizeClass.Compact) {
		GridCells.Fixed(preferenceManager.gridSize.value)
	} else {
		GridCells.Adaptive(artGridItemSize.dp)
	}
	LazyVerticalGrid(
		modifier = modifier.fillMaxSize(),
		state = state,
		columns = gridColumns,
		contentPadding = if (selectedViewMode == ListViewMode.Grid) {
			contentPadding + PaddingValues(
				start = 16.dp,
				top = 16.dp,
				end = 16.dp
			)
		} else {
			contentPadding
		},
		horizontalArrangement = horizontalArrangement,
		verticalArrangement = verticalArrangement,
		content = content
	)
}

@Composable
fun ArtGridItem(
	modifier: Modifier = Modifier,
	onClick: () -> Unit,
	onLongClick: (() -> Unit)? = null,
	coverArtId: String?,
	coverVersion: String? = null,
	title: String,
	subtitle: String? = null,
	playCount: Int? = null,
	overlay: (@Composable BoxScope.() -> Unit)? = null
) {
	val interactionSource = remember { MutableInteractionSource() }
	Column(
		modifier = Modifier
			.fillMaxWidth()
			.combinedClickable(
				interactionSource = interactionSource,
				indication = null,
				onClick = onClick,
				onLongClick = onLongClick
			)
			.semantics {
				contentDescription = title
			}
			.then(modifier)
	) {
		Box {
			CoverArt(
				coverArtId = coverArtId,
				coverVersion = coverVersion,
				contentDescription = title,
				modifier = Modifier.fillMaxWidth(),
				interactionSource = interactionSource
			)
			overlay?.invoke(this)
		}
		Text(
			text = title,
			style = MaterialTheme.typography.titleSmallEmphasized,
			modifier = Modifier
				.fillMaxWidth()
				.padding(top = 6.dp),
			maxLines = 2,
			overflow = TextOverflow.Ellipsis
		)
		subtitle?.let {
			Text(
				text = subtitle,
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				modifier = Modifier.fillMaxWidth(),
				maxLines = 1,
				overflow = TextOverflow.Ellipsis
			)
		}
		if (playCount != null && playCount > 0) {
			Text(
				text = pluralStringResource(R.plurals.count_plays, playCount, playCount),
				style = MaterialTheme.typography.labelSmall,
				color = MaterialTheme.colorScheme.primary,
				modifier = Modifier.fillMaxWidth(),
				maxLines = 1,
				overflow = TextOverflow.Ellipsis
			)
		}
	}
}

@Composable
fun ArtGridPlaceholder(
	modifier: Modifier = Modifier,
	viewMode: ListViewMode = ListViewMode.Grid
) {
	if (viewMode == ListViewMode.Grid) {
		Column(modifier = modifier) {
			Box(
				modifier = Modifier
					.fillMaxWidth()
					.aspectRatio(1f)
					.clip(RoundedCornerShape(16.0.dp))
					.shimmerLoading()
			)
			Box(
				modifier = Modifier
					.padding(top = 6.dp)
					.fillMaxWidth(0.8f)
					.height(16.dp)
					.clip(CircleShape)
					.shimmerLoading()
			)
			Box(
				modifier = Modifier
					.padding(top = 4.dp)
					.fillMaxWidth(0.6f)
					.height(14.dp)
					.clip(CircleShape)
					.shimmerLoading()
			)
		}
	} else {
		ListItem(
			leadingContent = {
				Box(
					modifier = Modifier
						.size(50.dp)
						.clip(RoundedCornerShape(8.0.dp))
						.shimmerLoading()
				)
			},
			content = {
				Box(
					modifier = Modifier
						.width(170.dp)
						.height(12.dp)
						.clip(CircleShape)
						.shimmerLoading()
				)
			},
			supportingContent = {
				Box(
					modifier = Modifier
						.width(120.dp)
						.padding(top = 6.dp)
						.height(12.dp)
						.clip(CircleShape)
						.shimmerLoading()
				)
			}
		)
	}
}

fun LazyGridScope.artGridPlaceholder(
	itemCount: Int = 8,
	viewMode: ListViewMode = ListViewMode.Grid
) {
	items(itemCount) {
		ArtGridPlaceholder(
			modifier = Modifier.fillMaxWidth(),
			viewMode = viewMode
		)
	}
}

fun <T> LazyGridScope.artGridError(
	state: UiState.Error<T>
) {
	item(span = { GridItemSpan(maxLineSpan) }) {
		ErrorBox(
			modifier = Modifier.animateItem(fadeInSpec = null),
			error = state
		)
	}
}
