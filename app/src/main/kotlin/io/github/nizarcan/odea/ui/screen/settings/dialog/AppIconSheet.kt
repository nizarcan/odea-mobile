/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.settings.dialog

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.manager.ui.AppIconManager
import io.github.nizarcan.odea.domain.model.settings.AppIconVariant
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.outlined.Check
import io.github.nizarcan.odea.icons.outlined.Close
import io.github.nizarcan.odea.ui.component.sheet.ModalBottomSheet
import org.koin.compose.koinInject

private val IconShape = RoundedCornerShape(percent = 25)

@Composable
internal fun AppIconPreview(variant: AppIconVariant, size: Dp) {
	val manager = koinInject<AppIconManager>()
	val pixels = with(LocalDensity.current) { size.roundToPx() }
	Image(
		bitmap = remember(variant, pixels) { manager.getIcon(variant, pixels) },
		contentDescription = null,
		modifier = Modifier.size(size).clip(IconShape)
	)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppIconSheet(
	current: AppIconVariant,
	onDismissRequest: () -> Unit,
	onApply: (AppIconVariant) -> Unit
) {
	var selected by rememberSaveable { mutableStateOf(current) }

	ModalBottomSheet(
		onDismissRequest = onDismissRequest,
		sheetState = rememberBottomSheetState(
			initialValue = SheetValue.Hidden,
			enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
		),
		sheetTitle = stringResource(R.string.option_choose_app_icon)
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 16.dp)
				.padding(bottom = 20.dp)
		) {
			Header(
				applyEnabled = selected != current,
				onClose = onDismissRequest,
				onApply = {
					onApply(selected)
					onDismissRequest()
				}
			)
			Spacer(Modifier.height(4.dp))
			Text(
				text = stringResource(R.string.info_app_icon),
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				modifier = Modifier.padding(horizontal = 4.dp)
			)
			Spacer(Modifier.height(8.dp))
			LazyVerticalGrid(
				columns = GridCells.Adaptive(minSize = 76.dp),
				modifier = Modifier
					.fillMaxWidth()
					.weight(1f, fill = false)
					.heightIn(max = 440.dp)
					.selectableGroup(),
				contentPadding = PaddingValues(4.dp),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp)
			) {
				items(AppIconVariant.displayOrder, key = { it.activityName }) { variant ->
					Tile(
						variant = variant,
						selected = variant == selected,
						onClick = { selected = variant }
					)
				}
			}
		}
	}
}

@Composable
private fun Header(
	applyEnabled: Boolean,
	onClose: () -> Unit,
	onApply: () -> Unit
) {
	val colors = MaterialTheme.colorScheme
	Row(
		modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
		verticalAlignment = Alignment.CenterVertically
	) {
		Box(
			modifier = Modifier
				.size(36.dp)
				.clip(RoundedCornerShape(10.dp))
				.background(colors.surfaceContainerHighest)
				.clickable(role = Role.Button, onClick = onClose),
			contentAlignment = Alignment.Center
		) {
			Icon(
				imageVector = Icons.Outlined.Close,
				contentDescription = stringResource(R.string.action_close),
				tint = colors.onSurface,
				modifier = Modifier.size(20.dp)
			)
		}
		Text(
			text = stringResource(R.string.option_choose_app_icon),
			style = MaterialTheme.typography.titleMedium,
			textAlign = TextAlign.Center,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.weight(1f)
		)
		Text(
			text = stringResource(R.string.action_apply),
			style = MaterialTheme.typography.labelLarge,
			color = if (applyEnabled) colors.primary else colors.onSurface.copy(alpha = .38f),
			modifier = Modifier
				.clip(CircleShape)
				.clickable(enabled = applyEnabled, role = Role.Button, onClick = onApply)
				.padding(8.dp)
		)
	}
}

@Composable
private fun Tile(
	variant: AppIconVariant,
	selected: Boolean,
	onClick: () -> Unit
) {
	val colors = MaterialTheme.colorScheme
	Column(
		modifier = Modifier
			.fillMaxWidth()
			.clip(RoundedCornerShape(14.dp))
			.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
			.padding(horizontal = 4.dp, vertical = 6.dp),
		horizontalAlignment = Alignment.CenterHorizontally
	) {
		Box(
			modifier = Modifier
				.border(2.dp, if (selected) colors.primary else Color.Transparent, IconShape)
				.padding(4.dp)
		) {
			AppIconPreview(variant, 56.dp)
			if (selected) {
				Box(
					modifier = Modifier
						.align(Alignment.BottomEnd)
						.size(18.dp)
						.clip(CircleShape)
						.background(colors.primary),
					contentAlignment = Alignment.Center
				) {
					Icon(
						imageVector = Icons.Outlined.Check,
						contentDescription = null,
						tint = colors.onPrimary,
						modifier = Modifier.size(12.dp)
					)
				}
			}
		}
		Spacer(Modifier.height(4.dp))
		Text(
			text = variant.displayName,
			style = MaterialTheme.typography.labelMedium,
			color = if (selected) colors.onSurface else colors.onSurfaceVariant,
			textAlign = TextAlign.Center,
			maxLines = 2,
			overflow = TextOverflow.Ellipsis
		)
	}
}
