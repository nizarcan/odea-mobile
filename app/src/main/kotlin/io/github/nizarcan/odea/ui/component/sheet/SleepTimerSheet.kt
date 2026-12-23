/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.component.sheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.manager.playback.SleepTimerManager
import io.github.nizarcan.odea.domain.manager.playback.SleepTimerMode
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.outlined.Bedtime
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.icons.outlined.Queue
import io.github.nizarcan.odea.icons.outlined.QueuePlayNext
import io.github.nizarcan.odea.ui.component.common.OptionCard
import io.github.nizarcan.odea.ui.util.label
import io.github.nizarcan.odea.ui.util.rememberNow
import io.github.nizarcan.odea.util.toHoursMinutesSeconds
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

enum class SleepTimerTab {
	TIME,
	SONGS
}

val durations = listOf(
	5.minutes,
	10.minutes,
	15.minutes,
	30.minutes,
	45.minutes,
	1.hours,
)

val audiobookDurations = listOf(
	15.minutes,
	30.minutes,
	45.minutes,
	1.hours,
)

val songCounts = listOf(1, 2, 3, 5, 10)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(
	onDismissRequest: (confirmed: Boolean) -> Unit
) {
	val sleepTimerManager = koinInject<SleepTimerManager>()
	val player = koinInject<PlayerRepository>()
	val currentMode by sleepTimerManager.mode.collectAsStateWithLifecycle()
	val audiobookState by player.audiobookState.collectAsStateWithLifecycle()
	val isBook = audiobookState.isBook
	val now = rememberNow(enabled = currentMode is SleepTimerMode.Time)

	var selectedTab by rememberSaveable(currentMode) {
		mutableStateOf(
			when (currentMode) {
				is SleepTimerMode.Songs, SleepTimerMode.EndOfQueue -> SleepTimerTab.SONGS
				else -> SleepTimerTab.TIME
			}
		)
	}

	ModalBottomSheet(
		onDismissRequest = { onDismissRequest(false) },
		sheetState = rememberBottomSheetState(
			initialValue = SheetValue.Hidden,
			enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
		),
		contentWindowInsets = {
			BottomSheetDefaults.modalWindowInsets.add(
				WindowInsets(
					left = 8.dp,
					right = 8.dp
				)
			)
		}
	) {
		Column(
			modifier = Modifier
				.verticalScroll(rememberScrollState())
				.padding(bottom = 16.dp),
			verticalArrangement = Arrangement.spacedBy(16.dp)
		) {
			Text(
				text = stringResource(R.string.action_sleep_timer),
				style = MaterialTheme.typography.titleLarge,
				modifier = Modifier.padding(horizontal = 16.dp)
			)

			if (isBook) {
				val bookPosition by player.bookPosition.collectAsStateWithLifecycle()
				// Books sleep by time or at the end of the current chapter. Song counts and the end
				// of a queue do not exist here.
				val activeRemaining = when (val mode = currentMode) {
					is SleepTimerMode.Time -> (mode.endTime - now)
						.coerceAtLeast(Duration.ZERO).label()

					is SleepTimerMode.EndOfChapter -> audiobookState.remainingAt(bookPosition).label()
					else -> null
				}
				if (activeRemaining != null) {
					Text(
						text = stringResource(R.string.audiobook_sleep_timer_remaining, activeRemaining),
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.primary,
						modifier = Modifier.padding(horizontal = 16.dp)
					)
				}

				FlowRow(
					modifier = Modifier.padding(horizontal = 16.dp),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
					maxItemsInEachRow = 4
				) {
					audiobookDurations.forEach { duration ->
						OptionCard(
							label = duration.label(),
							icon = Icons.Outlined.Bedtime,
							onClick = {
								sleepTimerManager.startTimer(duration)
								onDismissRequest(true)
							},
							modifier = Modifier.weight(1f)
						)
					}
				}

				if (audiobookState.hasChapters) {
					ListItem(
						onClick = {
							sleepTimerManager.startEndOfChapterTimer()
							onDismissRequest(true)
						},
						colors = ListItemDefaults.colors(containerColor = Color.Transparent),
						leadingContent = {
							Icon(
								imageVector = Icons.Outlined.Bedtime,
								contentDescription = null,
								tint = if (currentMode is SleepTimerMode.EndOfChapter) {
									MaterialTheme.colorScheme.primary
								} else {
									MaterialTheme.colorScheme.onSurfaceVariant
								}
							)
						},
						supportingContent = {
							val chapterPos by player.bookPosition.collectAsStateWithLifecycle()
							Text(
								stringResource(
									R.string.audiobook_end_of_chapter_in,
									audiobookState.remainingAt(chapterPos).toHoursMinutesSeconds()
								)
							)
						},
						contentPadding = PaddingValues(
							horizontal = 16.dp
						),
						content = {
							Text(
								text = stringResource(R.string.action_sleep_timer_chapter),
								color = if (currentMode is SleepTimerMode.EndOfChapter) {
									MaterialTheme.colorScheme.primary
								} else {
									Color.Unspecified
								}
							)
						}
					)
				}
			} else {
				PrimaryTabRow(
					selectedTabIndex = selectedTab.ordinal,
					containerColor = Color.Transparent,
					divider = {}
				) {
					Tab(
						selected = selectedTab == SleepTimerTab.TIME,
						onClick = { selectedTab = SleepTimerTab.TIME },
						text = { Text(stringResource(R.string.title_sleep_timer_time)) }
					)
					Tab(
						selected = selectedTab == SleepTimerTab.SONGS,
						onClick = { selectedTab = SleepTimerTab.SONGS },
						text = { Text(stringResource(R.string.title_sleep_timer_songs)) }
					)
				}

				when (selectedTab) {
					SleepTimerTab.TIME -> {
						FlowRow(
							modifier = Modifier.padding(horizontal = 16.dp),
							horizontalArrangement = Arrangement.spacedBy(8.dp),
							verticalArrangement = Arrangement.spacedBy(8.dp),
							maxItemsInEachRow = 3
						) {
							durations.forEach { duration ->
								OptionCard(
									label = duration.label(),
									icon = Icons.Outlined.Bedtime,
									onClick = {
										sleepTimerManager.startTimer(duration)
										onDismissRequest(true)
									},
									modifier = Modifier.weight(1f)
								)
							}
						}
					}

					SleepTimerTab.SONGS -> {
						Column(
							modifier = Modifier.padding(horizontal = 16.dp),
							verticalArrangement = Arrangement.spacedBy(8.dp)
						) {
							OptionCard(
								label = stringResource(R.string.action_sleep_timer_queue),
								icon = Icons.Outlined.QueuePlayNext,
								isActive = currentMode is SleepTimerMode.EndOfQueue,
								onClick = {
									sleepTimerManager.startEndOfQueueTimer()
									onDismissRequest(true)
								},
								modifier = Modifier.fillMaxWidth()
							)

							if (audiobookState.hasChapters) {
								OptionCard(
									label = stringResource(R.string.action_sleep_timer_chapter),
									icon = Icons.Outlined.Bedtime,
									isActive = currentMode is SleepTimerMode.EndOfChapter,
									onClick = {
										sleepTimerManager.startEndOfChapterTimer()
										onDismissRequest(true)
									},
									modifier = Modifier.fillMaxWidth()
								)
							}

							FlowRow(
								horizontalArrangement = Arrangement.spacedBy(8.dp),
								verticalArrangement = Arrangement.spacedBy(8.dp),
								maxItemsInEachRow = 3
							) {
								songCounts.forEach { count ->
									OptionCard(
										label = pluralStringResource(
											R.plurals.count_songs,
											count,
											count
										),
										icon = Icons.Outlined.Queue,
										isActive = (currentMode as? SleepTimerMode.Songs)?.remaining == count,
										onClick = {
											sleepTimerManager.startSongsTimer(count)
											onDismissRequest(true)
										},
										modifier = Modifier.weight(1f)
									)
								}
							}
						}
					}
				}
			}

			if (currentMode !is SleepTimerMode.Disabled) {
				Spacer(Modifier.height(8.dp))
				ListItem(
					onClick = {
						sleepTimerManager.stopTimer()
						onDismissRequest(true)
					},
					colors = ListItemDefaults.colors(containerColor = Color.Transparent)
				) {
					Text(
						stringResource(R.string.action_disable_sleep_timer),
						color = MaterialTheme.colorScheme.error,
						modifier = Modifier.fillMaxWidth(),
						textAlign = TextAlign.Center
					)
				}
			}
		}
	}
}
