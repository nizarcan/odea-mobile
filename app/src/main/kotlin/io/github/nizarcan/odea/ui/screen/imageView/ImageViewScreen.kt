/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.imageView

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import coil3.ImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import io.github.nizarcan.odea.di.LocalNavStack
import io.github.nizarcan.odea.di.LocalSharedTransitionScope
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.ui.component.common.CoverArt
import io.github.nizarcan.odea.ui.screen.imageView.component.ImageViewScreenTopBar
import io.github.nizarcan.odea.ui.util.EmphasizedDecelerateEasing
import io.github.nizarcan.odea.ui.util.toImageBitmap
import kotlin.math.abs
import kotlin.math.roundToInt
import coil3.compose.LocalPlatformContext as LocalCoilPlatformContext

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ImageViewScreen(
	coverArtId: String,
	title: String,
	sharedTransitionKey: String
) {
	val backStack = LocalNavStack.current

	val containerColor = Color.Black
	val contentColor = Color.White

	val swipeThreshold = 100f
	val scope = rememberCoroutineScope()
	val offsetY = remember { Animatable(0f) }
	var dismissed by rememberSaveable { mutableStateOf(false) }

	val sessionManager = koinInject<SessionManager>()
	val accountStore = koinInject<io.github.nizarcan.odea.domain.accounts.AccountStore>()
	val accountSession = koinInject<AccountSession>()
	val coverArtUri = remember(coverArtId) {
		sessionManager.getCoverArtUrl(coverArtId)
	}

	val coilPlatformContext = LocalCoilPlatformContext.current
	val loader = koinInject<ImageLoader>()
	val model = remember(coverArtUri) {
		val cacheKey = accountStore.coverCacheKey(accountSession.accountId, coverArtId)
		ImageRequest.Builder(coilPlatformContext)
			.data(coverArtUri)
			.allowHardware(false)
			.memoryCacheKey(cacheKey)
			.placeholderMemoryCacheKey(cacheKey)
			.diskCacheKey(cacheKey)
			.diskCachePolicy(CachePolicy.ENABLED)
			.memoryCachePolicy(CachePolicy.ENABLED)
			.build()
	}
	var cachedBitmap by remember(model) { mutableStateOf<ImageBitmap?>(null) }
	var loading by rememberSaveable { mutableStateOf(false) }

	val loadBitmap: suspend () -> ImageBitmap? = {
		cachedBitmap ?: run {
			val result = loader.execute(model)
			withContext(Dispatchers.Default) {
				result.image?.toImageBitmap()
			}?.also { cachedBitmap = it }
		}
	}

	fun handleSwipeRelease() {
		if (dismissed) return
		scope.launch {
			if (abs(offsetY.value) > swipeThreshold) {
				dismissed = true
				backStack.removeLastOrNull()
				offsetY.animateTo(offsetY.value * 2)
			} else {
				offsetY.animateTo(0f)
			}
		}
	}

	Scaffold(
		topBar = {
			ImageViewScreenTopBar(
				loadBitmap = loadBitmap,
				title = title,
				onSetLoading = { loading = it }
			)
		}
	) { contentPadding ->
		Surface(
			modifier = Modifier
				.fillMaxSize()
				.consumeWindowInsets(contentPadding),
			color = containerColor,
			contentColor = contentColor
		) {
			Box(
				modifier = Modifier
					.fillMaxSize()
					.draggable(
						orientation = Orientation.Vertical,
						state = rememberDraggableState { delta ->
							scope.launch {
								offsetY.snapTo(offsetY.value + delta)
							}
						},
						onDragStopped = { handleSwipeRelease() }
					),
				contentAlignment = Alignment.Center
			) {
				with(LocalSharedTransitionScope.current) {
					CoverArt(
						coverArtId = coverArtId,
						contentDescription = null,
						contentScale = ContentScale.Fit,
						square = true,
						modifier = Modifier
							.fillMaxWidth()
							.aspectRatio(1f)
							.offset { IntOffset(x = 0, y = offsetY.value.roundToInt()) }
							.sharedElement(
								sharedContentState = this@with.rememberSharedContentState(
									sharedTransitionKey
								),
								boundsTransform = BoundsTransform { _, _ ->
									tween(
										durationMillis = 500,
										easing = EmphasizedDecelerateEasing
									)
								},
								animatedVisibilityScope = LocalNavAnimatedContentScope.current
							),
						crossfadeMs = 0,
						shape = RectangleShape
					)
				}
				if (loading) {
					Box(Modifier
						.matchParentSize()
						.background(Color.Black.copy(alpha = 0.5f)))
					ContainedLoadingIndicator(Modifier.size(48.dp))
					NavigationBackHandler(
						state = rememberNavigationEventState(NavigationEventInfo.None),
						onBackCompleted = {}
					)
				}
			}
		}
	}
}
