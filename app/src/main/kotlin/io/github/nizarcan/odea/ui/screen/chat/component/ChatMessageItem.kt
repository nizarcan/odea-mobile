/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.chat.component

import androidx.compose.foundation.layout.size
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import io.github.nizarcan.odea.domain.model.DomainChatMessage
import org.koin.compose.koinInject
import io.github.nizarcan.odea.ui.util.rememberAvatarRequest

@Composable
fun ChatMessageItem(
	message: DomainChatMessage
) {
	val imageLoader = koinInject<ImageLoader>()
	val avatarModel = rememberAvatarRequest(message.username)

	ListItem(
		content = { Text(message.username) },
		supportingContent = { Text(message.message) },
		trailingContent = { Text(message.time.toString()) },
		leadingContent = {
			AsyncImage(
				model = avatarModel,
				imageLoader = imageLoader,
				contentDescription = null,
				modifier = Modifier
					.size(56.dp)
					.clip(MaterialTheme.shapes.medium)
			)
		}
	)
}

