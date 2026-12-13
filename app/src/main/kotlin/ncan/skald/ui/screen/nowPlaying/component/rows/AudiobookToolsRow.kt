/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.ui.screen.nowPlaying.component.rows

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import org.koin.compose.koinInject
import ncan.skald.R
import ncan.skald.di.LocalNavStack
import ncan.skald.domain.manager.playback.SleepTimerManager
import ncan.skald.domain.manager.playback.SleepTimerMode
import ncan.skald.icons.Icons
import ncan.skald.icons.outlined.Bedtime
import ncan.skald.icons.outlined.List
import ncan.skald.playback.PlayerRepository
import ncan.skald.ui.component.sheet.SleepTimerSheet
import ncan.skald.ui.navigation.Screen
import ncan.skald.ui.screen.nowPlaying.component.sheet.ChapterSheet
import ncan.skald.ui.util.formatPlaybackSpeed
import ncan.skald.ui.util.rememberNow
import ncan.skald.util.toHoursMinutesSeconds
import ncan.skald.util.toSummaryString
import kotlin.time.Duration

/**
 * The audiobook player's tools row: speed (with its current value), sleep timer (with the time
 * left when one is running) and the chapter list. Replaces the queue/lyrics actions of music.
 */
@Composable
fun NowPlayingAudiobookToolsRow() {
	val player = koinInject<PlayerRepository>()
	val sleepTimerManager = koinInject<SleepTimerManager>()
	val backStack = LocalNavStack.current
	val playerState by player.uiState.collectAsStateWithLifecycle()
	val audiobookState by player.audiobookState.collectAsStateWithLifecycle()
	val sleepMode by sleepTimerManager.mode.collectAsStateWithLifecycle()
	val now = rememberNow(enabled = sleepMode is SleepTimerMode.Time)

	var showSleepSheet by rememberSaveable { mutableStateOf(false) }
	var showChapterSheet by rememberSaveable { mutableStateOf(false) }

	val sleepRemaining: String? = when (val mode = sleepMode) {
		is SleepTimerMode.Time ->
			(mode.endTime - now).coerceAtLeast(Duration.ZERO).toSummaryString()

		is SleepTimerMode.EndOfChapter -> {
			val bookPosition by player.bookPosition.collectAsStateWithLifecycle()
			audiobookState.remainingAt(bookPosition).toHoursMinutesSeconds()
		}
		else -> null
	}

	Row(
		modifier = Modifier
			.fillMaxWidth()
			.padding(top = 4.dp),
		horizontalArrangement = Arrangement.Center
	) {
		Row(
			modifier = Modifier.widthIn(max = 320.dp),
			horizontalArrangement = Arrangement.spacedBy(28.dp),
			verticalAlignment = Alignment.Top
		) {
			AudiobookTool(
				label = stringResource(R.string.audiobook_tool_speed),
				onClick = dropUnlessResumed { backStack.add(Screen.PlaybackSpeed) }
			) {
				Text(
					text = formatPlaybackSpeed(playerState.playbackSpeed),
					style = MaterialTheme.typography.labelLarge
				)
			}

			AudiobookTool(
				label = stringResource(R.string.audiobook_tool_sleep),
				onClick = { showSleepSheet = true }
			) {
				if (sleepRemaining != null) {
					Text(
						text = sleepRemaining,
						style = MaterialTheme.typography.labelSmall
					)
				} else {
					Icon(
						imageVector = Icons.Outlined.Bedtime,
						contentDescription = null,
						modifier = Modifier.size(20.dp)
					)
				}
			}

			if (audiobookState.hasChapters) {
				AudiobookTool(
					label = stringResource(R.string.audiobook_tool_chapters),
					onClick = { showChapterSheet = true }
				) {
					Icon(
						imageVector = Icons.Outlined.List,
						contentDescription = null,
						modifier = Modifier.size(20.dp)
					)
				}
			}
		}
	}

	if (showSleepSheet) {
		SleepTimerSheet(onDismissRequest = { showSleepSheet = false })
	}

	if (showChapterSheet) {
		val bookPosition by player.bookPosition.collectAsStateWithLifecycle()
		ChapterSheet(
			chapters = audiobookState.chapters,
			currentChapterIndex = audiobookState.chapterIndex,
			bookPosition = bookPosition,
			onChapterSelected = { index ->
				player.seekToChapter(index)
				showChapterSheet = false
			},
			onDismissRequest = { showChapterSheet = false }
		)
	}
}

@Composable
private fun AudiobookTool(
	label: String,
	onClick: () -> Unit,
	content: @Composable () -> Unit
) {
	Column(
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(2.dp)
	) {
		FilledTonalIconButton(
			onClick = onClick,
			modifier = Modifier.size(40.dp)
		) {
			content()
		}
		Text(
			text = label,
			style = MaterialTheme.typography.labelSmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant
		)
	}
}
