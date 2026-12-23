/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.component.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.designsystem.theme.defaultFont
import io.github.nizarcan.odea.domain.update.AppUpdater
import io.github.nizarcan.odea.domain.update.UpdateInstallState
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.ui.component.common.Markdown
import io.github.nizarcan.odea.ui.component.common.SyncProgressBar
import io.github.nizarcan.odea.ui.component.dialog.LinkConfirmationDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangelogSheet() {
	val preferenceManager = koinInject<PreferenceManager>()
	val appUpdater = koinInject<AppUpdater>()
	val release by appUpdater.prompt.collectAsStateWithLifecycle()
	val installState by appUpdater.installState.collectAsStateWithLifecycle()
	var linkToOpen by rememberSaveable { mutableStateOf<String?>(null) }

	LaunchedEffect(Unit) {
		appUpdater.checkOnLaunch()
	}

	release?.let { release ->
		val busy = installState is UpdateInstallState.Downloading ||
			installState is UpdateInstallState.Installing

		ModalBottomSheet(
			onDismissRequest = { appUpdater.dismissPrompt() },
			sheetState = rememberBottomSheetState(
				initialValue = SheetValue.Hidden,
				enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
			)
		) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.verticalScroll(rememberScrollState())
					.padding(horizontal = 16.dp)
			) {
				Column(
					modifier = Modifier.fillMaxWidth(),
					horizontalAlignment = Alignment.CenterHorizontally
				) {
					Text(
						text = stringResource(R.string.title_update),
						style = MaterialTheme.typography.titleLarge,
						fontFamily = defaultFont(round = 100f)
					)
					Text(
						stringResource(R.string.info_update, release.tag),
						style = MaterialTheme.typography.bodyMedium
					)
				}

				Spacer(Modifier.height(8.dp))

				Markdown(
					text = release.body,
					modifier = Modifier
						.heightIn(max = 400.dp)
						.fillMaxWidth()
						.clip(MaterialTheme.shapes.large)
						.background(MaterialTheme.colorScheme.surfaceContainerHigh)
						.verticalScroll(rememberScrollState())
						.padding(10.dp)
				)

				Spacer(Modifier.height(8.dp))

				when (val state = installState) {
					is UpdateInstallState.Downloading -> UpdateStatus(
						text = stringResource(
							R.string.info_update_downloading,
							(state.progress * 100).toInt()
						),
						progress = state.progress
					)

					UpdateInstallState.Installing -> UpdateStatus(
						text = stringResource(R.string.info_update_installing),
						progress = null
					)

					is UpdateInstallState.Failed -> Text(
						text = state.reason ?: stringResource(R.string.info_update_failed),
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.error,
						textAlign = TextAlign.Center,
						modifier = Modifier
							.fillMaxWidth()
							.padding(vertical = 4.dp)
					)

					UpdateInstallState.Idle -> Unit
				}

				Spacer(Modifier.weight(1f))

				Button(
					onClick = {
						if (AppUpdater.canSelfInstall) {
							appUpdater.downloadAndInstall(release)
						} else {
							linkToOpen = release.url
						}
					},
					enabled = !busy,
					modifier = Modifier.fillMaxWidth(),
					shape = CircleShape
				) {
					Text(
						text = stringResource(
							if (installState is UpdateInstallState.Failed) {
								R.string.action_retry_update
							} else {
								R.string.action_update_app
							}
						),
						fontFamily = defaultFont(100)
					)
				}

				OutlinedButton(
					onClick = {
						appUpdater.dismissPrompt()
						preferenceManager.checkForUpdates = false
					},
					modifier = Modifier.fillMaxWidth(),
					shape = CircleShape
				) {
					Text(
						text = stringResource(R.string.action_dont_show_again),
						fontFamily = defaultFont(100)
					)
				}

				if (AppUpdater.canSelfInstall) {
					TextButton(
						onClick = { linkToOpen = release.url },
						modifier = Modifier.fillMaxWidth(),
						shape = CircleShape
					) {
						Text(
							text = stringResource(R.string.action_view_release),
							fontFamily = defaultFont(100)
						)
					}
				}
			}
		}
	}

	LinkConfirmationDialog(
		linkToOpen = linkToOpen,
		onDismissRequest = { linkToOpen = null }
	)
}

@Composable
private fun UpdateStatus(text: String, progress: Float?) {
	Column(
		modifier = Modifier
			.fillMaxWidth()
			.padding(vertical = 4.dp),
		horizontalAlignment = Alignment.CenterHorizontally
	) {
		SyncProgressBar(visible = true, progress = progress)
		Spacer(Modifier.height(4.dp))
		Text(
			text = text,
			style = MaterialTheme.typography.bodyMedium,
			color = MaterialTheme.colorScheme.onSurfaceVariant
		)
	}
}
