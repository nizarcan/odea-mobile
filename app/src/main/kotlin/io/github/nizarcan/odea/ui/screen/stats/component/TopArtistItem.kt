/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.stats.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.designsystem.theme.defaultFont
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.ui.component.common.CoverArt
import io.github.nizarcan.odea.ui.screen.stats.viewmodel.ArtistStats
import io.github.nizarcan.odea.ui.util.rememberColorSchemeFromCoverArt
import io.github.nizarcan.odea.util.toSummaryString

@Composable
fun TopArtistItem(
	stats: ArtistStats,
	ratio: Float,
	onClick: () -> Unit,
	onLongClick: () -> Unit
) {
	val artist = stats.artist
	val preferenceManager = koinInject<PreferenceManager>()
	val colorScheme = rememberColorSchemeFromCoverArt(artist.coverArtId)
	val barColor = colorScheme.primary

	ListItem(
		onClick = onClick,
		onLongClick = onLongClick,
		leadingContent = {
			CoverArt(
				coverArtId = artist.coverArtId,
				modifier = Modifier.size(56.dp),
				shape = preferenceManager.artistImageShape.decreasedShape
			)
		},
		overlineContent = {
			val listenTime = stats.listeningTime.toSummaryString()
			val plays =
				pluralStringResource(R.plurals.count_plays, stats.playCount, stats.playCount)
			Text(
				text = "$listenTime • $plays",
				fontWeight = FontWeight.SemiBold,
				fontFamily = defaultFont(round = 100f)
			)
		},
		supportingContent = {
			LinearProgressIndicator(
				progress = { ratio },
				modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .height(8.dp)
                    .clip(MaterialTheme.shapes.extraSmall),
				color = barColor,
				trackColor = barColor.copy(alpha = 0.2f),
				strokeCap = StrokeCap.Round
			)
		},
		verticalAlignment = Alignment.CenterVertically
	) {
		Text(artist.name)
	}
}
