/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.audiobook.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.audiobook.progressPercent
import io.github.nizarcan.odea.domain.model.audiobook.DomainAuthor
import io.github.nizarcan.odea.domain.model.audiobook.DomainBook
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.outlined.Check
import io.github.nizarcan.odea.icons.outlined.Download
import io.github.nizarcan.odea.ui.component.common.CoverArt
import io.github.nizarcan.odea.ui.component.common.Monogram
import io.github.nizarcan.odea.ui.component.layout.ArtGridItem

/** A Navic grid cell for a book with its progress / finished / downloaded overlay. */
@Composable
fun BookArtGridItem(
	book: DomainBook,
	modifier: Modifier = Modifier,
	subtitle: String? = book.authors.firstOrNull()?.name,
	onLongClick: (() -> Unit)? = null,
	onClick: () -> Unit
) {
	ArtGridItem(
		modifier = modifier,
		onClick = onClick,
		onLongClick = onLongClick,
		coverArtId = book.coverArtId,
		title = book.title,
		subtitle = subtitle,
		overlay = { BookCoverOverlay(book = book) }
	)
}

/** A Navic grid cell for a series, using the first book in sequence order as its cover. */
@Composable
fun SeriesArtGridItem(
	name: String,
	coverArtId: String?,
	started: Int,
	total: Int,
	modifier: Modifier = Modifier,
	onClick: () -> Unit
) {
	ArtGridItem(
		modifier = modifier,
		onClick = onClick,
		coverArtId = coverArtId,
		title = name,
		subtitle = stringResource(
			R.string.audiobook_series_progress,
			started,
			total
		)
	)
}

/** Author card with a cropped portrait or Navic's monogram when the author has no image. */
@Composable
fun AuthorArtGridItem(
	author: DomainAuthor,
	modifier: Modifier = Modifier,
	onClick: () -> Unit
) {
	Column(
		modifier = modifier
			.fillMaxWidth()
			.clickable(onClick = onClick)
	) {
		if (author.imageUrl != null) {
			CoverArt(
				modifier = Modifier.fillMaxWidth(),
				coverArtId = author.imageUrl,
				contentScale = ContentScale.Crop,
				contentDescription = author.name,
				shape = CircleShape
			)
		} else {
			Box(
				modifier = Modifier
					.fillMaxWidth()
					.aspectRatio(1f),
				contentAlignment = Alignment.Center
			) {
				Monogram(text = author.name, size = 112.dp)
			}
		}
		Text(
			text = author.name,
			style = MaterialTheme.typography.titleSmallEmphasized,
			fontWeight = FontWeight.SemiBold,
			maxLines = 2,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.padding(top = 6.dp)
		)
		Text(
			text = pluralStringResource(
				R.plurals.audiobook_books_count,
				author.books.size,
				author.books.size
			),
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis
		)
	}
}

@Composable
fun BoxScope.BookCoverOverlay(book: DomainBook) {
	if (book.isFinished) {
		CoverBadge(
			icon = {
				Icon(
					imageVector = Icons.Outlined.Check,
					contentDescription = null,
					tint = MaterialTheme.colorScheme.onPrimary,
					modifier = Modifier.size(13.dp)
				)
			},
			color = MaterialTheme.colorScheme.primary
		)
	} else if (book.isDownloaded) {
		CoverBadge(
			icon = {
				Icon(
					imageVector = Icons.Outlined.Download,
					contentDescription = null,
					tint = MaterialTheme.colorScheme.onSecondaryContainer,
					modifier = Modifier.size(12.dp)
				)
			},
			color = MaterialTheme.colorScheme.secondaryContainer
		)
	}

	if (book.hasProgress) {
		LinearProgressIndicator(
			progress = { progressPercent(book) / 100f },
			modifier = Modifier
				.align(Alignment.BottomCenter)
				.fillMaxWidth()
				.height(3.dp),
			drawStopIndicator = {}
		)
	}
}

@Composable
private fun BoxScope.CoverBadge(
	icon: @Composable () -> Unit,
	color: androidx.compose.ui.graphics.Color
) {
	Box(
		modifier = Modifier
			.align(Alignment.TopEnd)
			.padding(6.dp)
			.size(22.dp)
			.clip(CircleShape)
			.background(color),
		contentAlignment = Alignment.Center
	) {
		icon()
	}
}

/** Cover for the author page, cropped or replaced by a monogram. */
@Composable
fun AuthorAvatar(
	name: String,
	imageUrl: String?,
	modifier: Modifier = Modifier,
	size: Dp = 132.dp
) {
	if (imageUrl != null) {
		CoverArt(
			modifier = modifier.size(size),
			coverArtId = imageUrl,
			contentScale = ContentScale.Crop,
			contentDescription = name,
			shape = CircleShape
		)
	} else {
		Monogram(text = name, size = size)
	}
}

