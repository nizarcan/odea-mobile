/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.component.common

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.transitionFactory
import org.koin.compose.koinInject
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.di.OdeaTransitionFactory
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.ui.util.fakeShadow
import coil3.compose.LocalPlatformContext as LocalCoilPlatformContext

@Composable
fun CoverArt(
	modifier: Modifier = Modifier,
	coverArtId: String?,
	coverVersion: String? = null,
	contentScale: ContentScale = if (coverArtId?.startsWith("ar-") == true) ContentScale.Crop else ContentScale.Fit,
	contentDescription: String? = null,
	onClick: (() -> Unit)? = null,
	onLongClick: (() -> Unit)? = null,
	onLoad: (() -> Unit)? = null,
	square: Boolean = true,
	crossfadeMs: Int = 500,
	shadowElevation: Dp = 0.dp,
	fakeShadowElevation: Dp = 0.dp,
	rotationZ: Float = 0f,
	interactionSource: MutableInteractionSource? = null,
	shape: Shape? = null
) {
	val coilPlatformContext = LocalCoilPlatformContext.current

	val imageLoader = koinInject<ImageLoader>()
	val sessionManager = koinInject<SessionManager>()
	val accountStore = koinInject<AccountStore>()
	val accountSession = koinInject<AccountSession>()
	val preferenceManager = koinInject<PreferenceManager>()

	val shape = shape ?: if (!coverArtId.orEmpty().startsWith("ar-")) {
		preferenceManager.coverArtShape.shape
	} else {
		preferenceManager.artistImageShape.shape
	}

	val model = remember(coverArtId, coverVersion, crossfadeMs) {
		val cacheKey = accountStore.coverCacheKey(accountSession.accountId, coverArtId, coverVersion)
		ImageRequest.Builder(coilPlatformContext)
			.data(coverArtId?.let { sessionManager.getCoverArtUrl(it) })
			.memoryCacheKey(cacheKey)
			.placeholderMemoryCacheKey(cacheKey)
			.diskCacheKey(cacheKey)
			.diskCachePolicy(CachePolicy.ENABLED)
			.memoryCachePolicy(CachePolicy.ENABLED)
			.transitionFactory(OdeaTransitionFactory(crossfadeMs))
			.build()
	}

	val commonModifier = modifier
		.then(if (square) Modifier.aspectRatio(1f) else Modifier)
		.then(
			if (shadowElevation > 0.dp) Modifier.shadow(shadowElevation, shape)
			else Modifier
		)
		.fakeShadow(fakeShadowElevation, rotationZ, shape = shape)
		.graphicsLayer {
			this.rotationZ = rotationZ
			clip = true
			this.shape = shape
		}
		.background(MaterialTheme.colorScheme.surfaceContainer)
		.then(
			if (onClick != null)
				Modifier.combinedClickable(
					onClick = onClick,
					onLongClick = onLongClick,
					interactionSource = interactionSource
				)
			else Modifier
		)
		.then(
			if (interactionSource != null)
				Modifier.indication(interactionSource, ripple())
			else Modifier
		)

	if (coverArtId == null) return Box(commonModifier)
	AsyncImage(
		model = model,
		imageLoader = imageLoader,
		contentDescription = contentDescription,
		modifier = commonModifier,
		contentScale = contentScale,
		onSuccess = onLoad?.let { callback -> { callback() } }
	)
}
