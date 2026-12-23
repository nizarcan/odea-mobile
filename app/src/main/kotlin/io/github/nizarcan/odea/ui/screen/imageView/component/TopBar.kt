/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.imageView.component

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.di.LocalSnackBarState
import io.github.nizarcan.odea.domain.manager.ui.ShareManager
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.outlined.MoreVert
import io.github.nizarcan.odea.ui.component.layout.NestedTopBar
import io.github.nizarcan.odea.ui.component.layout.NestedTopBarButtonDefaults
import io.github.nizarcan.odea.ui.component.layout.NestedTopBarDefaults
import io.github.nizarcan.odea.ui.component.layout.TopBarButton
import io.github.nizarcan.odea.util.Logger

@Composable
fun ImageViewScreenTopBar(
	loadBitmap: suspend () -> ImageBitmap?,
	title: String,
	onSetLoading: (Boolean) -> Unit
) {
	val resources = LocalResources.current
	val snackBarState = LocalSnackBarState.current
	val shareManager = koinInject<ShareManager>()

	val scope = rememberCoroutineScope()

	val containerColor = Color.Black
	val contentColor = Color.White
	val buttonColors = NestedTopBarButtonDefaults.colors(
		containerColor = containerColor,
		contentColor = contentColor
	)

	NestedTopBar(
		title = {},
		colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
		navigationAction = { NestedTopBarDefaults.NavigationAction(colors = buttonColors) },
		actions = {
			Box {
				var expanded by rememberSaveable { mutableStateOf(false) }
				TopBarButton(
					onClick = { expanded = true },
					colors = buttonColors
				) {
					Icon(
						imageVector = Icons.Outlined.MoreVert,
						contentDescription = stringResource(R.string.action_more)
					)
				}
				DropdownMenu(
					expanded = expanded,
					onDismissRequest = { expanded = false }
				) {
					DropdownMenuItem(
						text = { Text(stringResource(R.string.action_share)) },
						onClick = {
							expanded = false
							scope.launch {
								onSetLoading(true)
								try {
									loadBitmap()?.let { shareManager.shareImage(it, "$title.png") }
								} finally {
									onSetLoading(false)
								}
							}
						}
					)
					DropdownMenuItem(
						text = { Text(stringResource(R.string.action_save)) },
						onClick = {
							expanded = false
							scope.launch {
								onSetLoading(true)
								try {
									val bitmap = loadBitmap()
									if (bitmap != null) {
										shareManager.saveImage(bitmap, "$title.png")
										onSetLoading(false)
										snackBarState.showSnackbar(
											message = resources.getString(R.string.notice_image_saved)
										)
									} else {
										onSetLoading(false)
									}
								} catch (ex: Exception) {
									onSetLoading(false)
									Logger.e("ImageViewScreenTopBar", "couldn't save", ex)
									ex.message?.let {
										snackBarState.showSnackbar(message = it)
									}
								}
							}
						}
					)
				}
			}
		}
	)
}
