/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.component.common

import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import org.koin.compose.koinInject
import io.github.nizarcan.odea.domain.model.settings.MarqueeSpeed
import io.github.nizarcan.odea.preferences.PreferenceManager

private fun MarqueeSpeed.toVelocityDp(): Dp = when (this) {
	MarqueeSpeed.Disabled -> 0.dp
	MarqueeSpeed.Slow -> 20.dp
	MarqueeSpeed.Medium -> 32.dp
	MarqueeSpeed.Fast -> 64.dp
}

@Composable
fun MarqueeText(
	text: String,
	style: TextStyle = LocalTextStyle.current,
	modifier: Modifier = Modifier
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val speed = preferenceManager.marqueeSpeed
	if (speed != MarqueeSpeed.Disabled) {
		Text(
			text = text,
			maxLines = 1,
			style = style,
			modifier = modifier.basicMarquee(
				iterations = Int.MAX_VALUE,
				initialDelayMillis = 3000,
				repeatDelayMillis = 1500,
				spacing = MarqueeSpacing(24.dp),
				velocity = speed.toVelocityDp()
			)
		)
	} else {
		Text(
			text = text,
			maxLines = 1,
			style = style,
			overflow = TextOverflow.Ellipsis,
			modifier = modifier
		)
	}
}

@Composable
fun MarqueeText(
	text: AnnotatedString,
	style: TextStyle = LocalTextStyle.current,
	inlineContent: PersistentMap<String, InlineTextContent> = persistentMapOf(),
	modifier: Modifier = Modifier
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val speed = preferenceManager.marqueeSpeed
	if (speed != MarqueeSpeed.Disabled) {
		Text(
			text = text,
			maxLines = 1,
			style = style,
			inlineContent = inlineContent,
			modifier = modifier.basicMarquee(
				iterations = Int.MAX_VALUE,
				initialDelayMillis = 3000,
				repeatDelayMillis = 1500,
				spacing = MarqueeSpacing(24.dp),
				velocity = speed.toVelocityDp()
			)
		)
	} else {
		Text(
			text = text,
			maxLines = 1,
			style = style,
			overflow = TextOverflow.Ellipsis,
			inlineContent = inlineContent,
			modifier = modifier
		)
	}
}
