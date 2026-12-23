/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.component.layout

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation3.runtime.NavKey
import androidx.paging.compose.LazyPagingItems
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalNavStack

fun <T : Any> LazyGridScope.horizontalSection(
	seeAll: Boolean,
	title: Int,
	destination: NavKey,
	state: LazyPagingItems<T>,
	key: ((T) -> Any)? = null,
	itemContent: @Composable LazyItemScope.(T) -> Unit,
) {
	if (state.itemCount == 0) return

	header(title, destination = destination, active = seeAll)

	item(key = "section_$title", contentType = "horizontal_section", span = { GridItemSpan(maxLineSpan) }) {
		LazyRow(
			modifier = Modifier
				.animateContentSize(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()),
			horizontalArrangement = Arrangement.spacedBy(12.dp),
			contentPadding = PaddingValues(horizontal = 16.dp)
		) {
			if (state.itemCount == 0) {
				items(8) {
					ArtGridPlaceholder(Modifier.width(150.dp))
				}
			} else {
				items(
					count = state.itemCount,
					key = if (key != null) { index -> state.peek(index)?.let(key) ?: index } else null
				) { index ->
					val item = state[index] ?: return@items

					itemContent(item)
				}
			}
		}
	}
}

fun <T : Any> LazyGridScope.horizontalSection(
	seeAll: Boolean,
	title: Int,
	destination: NavKey,
	state: List<T>,
	key: ((T) -> Any)? = null,
	itemContent: @Composable LazyItemScope.(T) -> Unit,
) {
	if (state.isEmpty()) return

	header(title, destination = destination, active = seeAll)

	item(key = "section_$title", contentType = "horizontal_section", span = { GridItemSpan(maxLineSpan) }) {
		LazyRow(
			modifier = Modifier
				.animateContentSize(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()),
			horizontalArrangement = Arrangement.spacedBy(12.dp),
			contentPadding = PaddingValues(horizontal = 16.dp)
		) {
			items(
				count = state.size,
				key = if (key != null) { index -> key(state[index]) } else null
			) { index ->
				itemContent(state[index])
			}
		}
	}
}

fun LazyGridScope.header(
	title: Int,
	vararg formatArgs: Any,
	destination: NavKey,
	active: Boolean
) {
	item(span = { GridItemSpan(1) }) {
		Text(
			stringResource(title, formatArgs),
			style = MaterialTheme.typography.titleMediumEmphasized,
			fontWeight = FontWeight(600),
			modifier = Modifier
				.heightIn(min = 32.dp)
				.padding(top = 12.dp, start = 16.dp)
				.semantics { heading() }
		)
	}
	if (active) {
		item(span = { GridItemSpan(1) }) {
			val backStack = LocalNavStack.current
			Text(
				stringResource(R.string.action_see_all),
				fontSize = 12.sp,
				color = MaterialTheme.colorScheme.primary,
				textAlign = TextAlign.Right,
				modifier = Modifier
					.heightIn(min = 32.dp)
					.padding(top = 12.dp, end = 16.dp)
					.clickable(
						interactionSource = null,
						indication = null,
						onClick = dropUnlessResumed {
					    	backStack.add(destination)
					    }
					)
			)
		}
	}
}

fun LazyGridScope.header(title: String) {
	item(span = { GridItemSpan(1) }) {
		Text(
			title,
			style = MaterialTheme.typography.titleMediumEmphasized,
			fontWeight = FontWeight(600),
			modifier = Modifier
				.heightIn(min = 32.dp)
				.padding(top = 12.dp, start = 16.dp)
				.semantics { heading() }
		)
	}
}

fun <T : Any> LazyGridScope.horizontalSection(
	title: String,
	state: List<T>,
	key: ((T) -> Any)? = null,
	itemContent: @Composable LazyItemScope.(T) -> Unit,
) {
	if (state.isEmpty()) return

	header(title)

	item(key = "section_$title", contentType = "horizontal_section", span = { GridItemSpan(maxLineSpan) }) {
		LazyRow(
			modifier = Modifier
				.animateContentSize(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()),
			horizontalArrangement = Arrangement.spacedBy(12.dp),
			contentPadding = PaddingValues(horizontal = 16.dp)
		) {
			items(
				count = state.size,
				key = if (key != null) { index -> key(state[index]) } else null
			) { index ->
				itemContent(state[index])
			}
		}
	}
}
