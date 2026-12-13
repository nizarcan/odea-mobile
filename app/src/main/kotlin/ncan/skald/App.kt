/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald

import android.annotation.SuppressLint
import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.unveilIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy.Companion.detailPane
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy.Companion.listPane
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.navigation3.ui.NavDisplay.popTransitionSpec
import androidx.navigation3.ui.NavDisplay.predictivePopTransitionSpec
import androidx.navigation3.ui.NavDisplay.transitionSpec
import androidx.navigationevent.NavigationEvent
import androidx.savedstate.serialization.SavedStateConfiguration
import kotlinx.coroutines.flow.collectLatest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import org.koin.compose.koinInject
import ncan.skald.designsystem.theme.SkaldTheme
import ncan.skald.di.LocalBottomBarScrollManager
import ncan.skald.di.LocalNavStack
import ncan.skald.di.LocalSharedTransitionScope
import ncan.skald.di.LocalSizeClass
import ncan.skald.di.LocalSnackBarState
import ncan.skald.domain.manager.session.SessionManager
import ncan.skald.domain.manager.session.SessionState
import ncan.skald.domain.manager.ui.BottomBarScrollManager
import ncan.skald.domain.manager.ui.SnackBarManager
import ncan.skald.domain.model.settings.ExplicitContentPlayback
import ncan.skald.domain.update.AppUpdater
import ncan.skald.playback.PlayerRepository
import ncan.skald.preferences.PreferenceManager
import ncan.skald.ui.component.layout.SideBar
import ncan.skald.ui.component.sheet.ChangelogSheet
import ncan.skald.ui.component.snackbar.SkaldSnackBar
import ncan.skald.ui.component.snackbar.SwipeableSnackBarHost
import ncan.skald.ui.navigation.BottomSheetSceneStrategy
import ncan.skald.ui.navigation.NowPlayingSceneStrategy
import ncan.skald.ui.navigation.Screen
import ncan.skald.ui.screen.album.AlbumListScreen
import ncan.skald.ui.screen.artist.ArtistDetailScreen
import ncan.skald.ui.screen.artist.ArtistListScreen
import ncan.skald.ui.screen.audiobook.AudiobookDownloadsScreen
import ncan.skald.ui.screen.audiobook.AudiobookHomeScreen
import ncan.skald.ui.screen.audiobook.AudiobookLibraryScreen
import ncan.skald.ui.screen.audiobook.AudiobookSearchScreen
import ncan.skald.ui.screen.audiobook.BookAuthorDetailScreen
import ncan.skald.ui.screen.audiobook.BookDetailScreen
import ncan.skald.ui.screen.audiobook.SeriesDetailScreen
import ncan.skald.ui.screen.chat.ChatScreen
import ncan.skald.ui.screen.collection.CollectionDetailScreen
import ncan.skald.ui.screen.genre.GenreDetailScreen
import ncan.skald.ui.screen.genre.GenreListScreen
import ncan.skald.ui.screen.imageView.ImageViewScreen
import ncan.skald.ui.screen.library.LibraryScreen
import ncan.skald.ui.screen.login.LoginScreen
import ncan.skald.ui.screen.lyrics.LyricsScreen
import ncan.skald.ui.screen.nowPlaying.NowPlayingScreen
import ncan.skald.ui.screen.nowPlaying.PlaybackSpeedScreen
import ncan.skald.ui.screen.playlist.PlaylistListScreen
import ncan.skald.ui.screen.queue.QueueScreen
import ncan.skald.ui.screen.radio.RadioListScreen
import ncan.skald.ui.screen.search.SearchScreen
import ncan.skald.ui.screen.settings.AudioEffectsScreen
import ncan.skald.ui.screen.settings.BottomBarScreen
import ncan.skald.ui.screen.settings.FontsScreen
import ncan.skald.ui.screen.settings.SettingsAboutScreen
import ncan.skald.ui.screen.settings.SettingsAlternativeAddressesScreen
import ncan.skald.ui.screen.settings.SettingsAppIconScreen
import ncan.skald.ui.screen.settings.SettingsAppearanceScreen
import ncan.skald.ui.screen.settings.SettingsConnectionOptionsScreen
import ncan.skald.ui.screen.settings.SettingsCustomHeadersScreen
import ncan.skald.ui.screen.settings.SettingsDataStorageScreen
import ncan.skald.ui.screen.settings.SettingsDeveloperScreen
import ncan.skald.ui.screen.settings.SettingsDownloadQualityScreen
import ncan.skald.ui.screen.settings.SettingsEqualizerScreen
import ncan.skald.ui.screen.settings.SettingsLogsScreen
import ncan.skald.ui.screen.settings.SettingsNowPlayingScreen
import ncan.skald.ui.screen.settings.SettingsPlaybackScreen
import ncan.skald.ui.screen.settings.SettingsScreen
import ncan.skald.ui.screen.settings.SettingsStreamingQualityScreen
import ncan.skald.ui.screen.settings.SettingsThemesScreen
import ncan.skald.ui.screen.share.ShareListScreen
import ncan.skald.ui.screen.song.SongDetailScreen
import ncan.skald.ui.screen.song.SongDetailSheet
import ncan.skald.ui.screen.song.SongListScreen
import ncan.skald.ui.screen.starred.StarredScreen
import ncan.skald.ui.screen.stats.StatisticsScreen
import ncan.skald.ui.util.Material3Transitions

@OptIn(ExperimentalSerializationApi::class)
private val config = SavedStateConfiguration {
	serializersModule = SerializersModule {
		polymorphic(NavKey::class) {
			subclassesOfSealed<Screen>()
		}
	}
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun App() {
	val density = LocalDensity.current
	val activity = LocalActivity.current!!
	val resources = LocalResources.current
	val context = koinInject<Context>()

	val sizeClass = calculateWindowSizeClass(activity)
	val sessionManager = koinInject<SessionManager>()
	val preferenceManager = koinInject<PreferenceManager>()

	val sessionState by sessionManager.sessionState.collectAsStateWithLifecycle()
	val audiobookMode = sessionManager.audiobooks != null
	val initialScreen: Screen = when {
		sessionState is SessionState.Unauthenticated -> Screen.Login
		audiobookMode -> Screen.AudiobookHome()
		else -> Screen.Library()
	}
	val backStack = rememberNavBackStack(config, initialScreen)

	LaunchedEffect(sessionState) {
		when (sessionState) {
			is SessionState.Unauthenticated if backStack.lastOrNull() != Screen.Login -> {
				backStack.clear()
				backStack.add(Screen.Login)
			}

			is SessionState.Authenticated if backStack.lastOrNull() == Screen.Login -> {
				backStack.clear()
				backStack.add(if (audiobookMode) Screen.AudiobookHome() else Screen.Library())
			}
			else -> {}
		}
	}

	val snackBarState = remember { SnackbarHostState() }
	val snackBarManager = koinInject<SnackBarManager>()

	LaunchedEffect(Unit) {
		snackBarManager.events.collectLatest { event ->
			val actionLabelRes = event.actionLabelRes
			val actionLabel = actionLabelRes?.let { resources.getString(it) }
			val duration = if (actionLabelRes != null) {
				SnackbarDuration.Long
			} else {
				SnackbarDuration.Short
			}
			val result = snackBarState.showSnackbar(
				message = resources.getString(event.resource, *event.args.toTypedArray()),
				actionLabel = actionLabel,
				duration = duration
			)
			if (result == SnackbarResult.ActionPerformed) {
				event.onAction?.invoke(context)
			}
		}
	}

	val scrollManager = remember {
		BottomBarScrollManager(with(density) { 50.dp.toPx() })
	}

	var appStarted by rememberSaveable { mutableStateOf(false) }

	LaunchedEffect(Unit) {
		if (!appStarted) {
			appStarted = true
			if (preferenceManager.explicitContentPlayback == ExplicitContentPlayback.SkipForThisSession) {
				preferenceManager.explicitContentPlayback = ExplicitContentPlayback.Allowed
			}
		}
	}

	SharedTransitionLayout {
		CompositionLocalProvider(
			LocalNavStack provides backStack,
			LocalSnackBarState provides snackBarState,
			LocalSharedTransitionScope provides this@SharedTransitionLayout,
			LocalBottomBarScrollManager provides scrollManager,
			LocalSizeClass provides sizeClass
		) {
			SkaldTheme {
				val showSideBar by remember(backStack, sizeClass.widthSizeClass) {
					derivedStateOf {
						sizeClass.widthSizeClass >= WindowWidthSizeClass.Medium &&
							Screen.Login !in backStack
					}
				}
				val isAtRoot by remember(backStack) {
					derivedStateOf { backStack.size == 1 }
				}
				val nowPlayingSceneStrategy = remember { NowPlayingSceneStrategy<NavKey>() }
				val bottomSheetSceneStrategy = remember { BottomSheetSceneStrategy<NavKey>() }
				val listDetailSceneStrategy = rememberListDetailSceneStrategy<NavKey>()
				val sceneStrategies = remember(
					nowPlayingSceneStrategy,
					bottomSheetSceneStrategy,
					listDetailSceneStrategy
				) {
					listOf(
						nowPlayingSceneStrategy,
						bottomSheetSceneStrategy,
						listDetailSceneStrategy
					)
				}
				val saveableDecorator = rememberSaveableStateHolderNavEntryDecorator<NavKey>()
				val viewModelDecorator = rememberViewModelStoreNavEntryDecorator<NavKey>()
				val entryDecorators = remember(saveableDecorator, viewModelDecorator) {
					listOf(saveableDecorator, viewModelDecorator)
				}
				val navEntryProvider = remember(isAtRoot) {
					entryProvider(isAtRoot)
				}

				Row(modifier = Modifier.fillMaxSize()) {
					if (showSideBar) {
						SideBar()
					}
					@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
					Scaffold(
						modifier = Modifier.nestedScroll(scrollManager.connection),
						snackbarHost = {
							SwipeableSnackBarHost(hostState = snackBarState) { snackBarData, offset ->
								SkaldSnackBar(
									snackBarData = snackBarData,
									modifier = Modifier.offset(x = offset)
								)
							}
						}
					) { _ ->
						NavDisplay(
							modifier = Modifier
								.weight(1f)
								.consumeWindowInsets(
									WindowInsets.safeDrawing.only(WindowInsetsSides.Start)
								),
							backStack = backStack,
							sceneStrategies = sceneStrategies,
							entryDecorators = entryDecorators,
							onBack = {
								if (backStack.size >= 2) {
									backStack.removeLastOrNull()
								}
							},
							entryProvider = navEntryProvider,
							sharedTransitionScope = this@SharedTransitionLayout,
							transitionSpec = {
								Material3Transitions.SharedXAxisEnterTransition(
									density
								) togetherWith Material3Transitions.SharedXAxisExitTransition(
									density
								)
							},
							popTransitionSpec = {
								Material3Transitions.SharedXAxisPopEnterTransition(
									density
								) togetherWith Material3Transitions.SharedXAxisPopExitTransition(
									density
								)
							},
							predictivePopTransitionSpec = { edge ->
								if (preferenceManager.enablePredictiveBackAnimations) {
									val mult = if (edge == NavigationEvent.EDGE_RIGHT) -1 else 1
									val enter = unveilIn()
										.plus(scaleIn(initialScale = 0.25f))
										.plus(
											slideInHorizontally(
											animationSpec = tween(500, easing = EaseOutQuart),
											initialOffsetX = { (-it * 25) * mult }
										))
									val exit = scaleOut(targetScale = 0.9f)
										.plus(
											slideOutHorizontally(
											animationSpec = tween(300, easing = EaseOutQuart),
											targetOffsetX = { (it / 10) * mult }
										))
									enter togetherWith exit
								} else {
									ContentTransform(EnterTransition.None, ExitTransition.None)
								}
							}
						)
					}
				}
				if (AppUpdater.isSupported) {
					ChangelogSheet()
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalMaterial3Api::class)
private fun entryProvider(
	isAtRoot: Boolean
): (NavKey) -> (NavEntry<NavKey>) {
	val fadeSpec = ContentTransform(fadeIn(), fadeOut())

	val navtabMetadata = if (isAtRoot)
		listPane("root")
			.plus(transitionSpec { fadeSpec })
			.plus(popTransitionSpec { fadeSpec })
			.plus(predictivePopTransitionSpec { fadeSpec })
	else listPane("root")
	val imageViewMetadata = transitionSpec { ContentTransform(fadeIn(), ExitTransition.None) }
		.plus(popTransitionSpec { ContentTransform(EnterTransition.None, fadeOut()) })
		.plus(predictivePopTransitionSpec { ContentTransform(EnterTransition.None, fadeOut()) })

	return androidx.navigation3.runtime.entryProvider {
		// tabs
		entry<Screen.Library>(metadata = navtabMetadata) {
			LibraryScreen()
		}
		entry<Screen.Starred>(metadata = navtabMetadata) {
			StarredScreen()
		}
		entry<Screen.AlbumList>(metadata = navtabMetadata) { key ->
			AlbumListScreen(key.nested, key.listType)
		}
		entry<Screen.PlaylistList>(metadata = navtabMetadata) { key ->
			PlaylistListScreen(key.nested)
		}
		entry<Screen.ArtistList>(metadata = navtabMetadata) { key ->
			ArtistListScreen(key.nested, key.listType)
		}
		entry<Screen.GenreList>(metadata = navtabMetadata) { key ->
			GenreListScreen(key.nested)
		}
		entry<Screen.GenreDetail> { key ->
			GenreDetailScreen(key.genreName)
		}
		entry<Screen.SongList>(metadata = navtabMetadata) { key ->
			SongListScreen(key.nested, key.listType)
		}

		entry<Screen.RadioList>(metadata = navtabMetadata) { key ->
			RadioListScreen(key.nested)
		}

		// audiobook shell
		entry<Screen.AudiobookHome>(metadata = navtabMetadata) {
			AudiobookHomeScreen()
		}
		entry<Screen.AudiobookLibrary>(metadata = navtabMetadata) {
			AudiobookLibraryScreen()
		}
		entry<Screen.AudiobookDownloads>(metadata = navtabMetadata) {
			AudiobookDownloadsScreen()
		}
		entry<Screen.BookDetail> { key ->
			BookDetailScreen(key.albumId)
		}
		entry<Screen.SeriesDetail> { key ->
			SeriesDetailScreen(key.seriesId)
		}
		entry<Screen.BookAuthorDetail> { key ->
			BookAuthorDetailScreen(key.authorId)
		}
		entry<Screen.AudiobookSearch>(metadata = navtabMetadata) {
			AudiobookSearchScreen()
		}

		// misc
		entry<Screen.Login> {
			LoginScreen()
		}
		entry<Screen.ImageView>(metadata = imageViewMetadata) { key ->
			ImageViewScreen(
				coverArtId = key.coverArtId,
				title = key.title,
				sharedTransitionKey = key.sharedTransitionKey
			)
		}
		entry<Screen.Chat> {
			ChatScreen()
		}
		entry<Screen.NowPlaying>(
			metadata = NowPlayingSceneStrategy.bottomSheet(maxWidth = Dp.Unspecified)
		) {
			NowPlayingScreen()
		}
		entry<Screen.Lyrics>(metadata = NowPlayingSceneStrategy.bottomSheet(isTransparent = true)) {
			val player = koinInject<PlayerRepository>()
			val playerState by player.uiState.collectAsStateWithLifecycle()
			val song = playerState.currentSong
			LyricsScreen(song)
		}
		entry<Screen.Queue>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
			QueueScreen()
		}
		entry<Screen.PlaybackSpeed>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
			PlaybackSpeedScreen()
		}
		entry<Screen.CollectionDetail>(metadata = detailPane("root")) { key ->
			CollectionDetailScreen(key.collectionId)
		}
		entry<Screen.SongDetailScreen> { key ->
			SongDetailScreen(
				songId = key.songId,
				initialCoverArtId = key.coverArtId
			)
		}
		entry<Screen.SongDetailSheet>(
			metadata = { key ->
				BottomSheetSceneStrategy.bottomSheet(coverArtId = key.coverArtId)
			}
		) { key ->
			SongDetailSheet(
				songId = key.songId,
				initialCoverArtId = key.coverArtId
			)
		}
		entry<Screen.Search>(metadata = navtabMetadata) { key ->
			SearchScreen(key.nested)
		}
		entry<Screen.ShareList> {
			ShareListScreen()
		}
		entry<Screen.ArtistDetail> { key ->
			ArtistDetailScreen(key.artist)
		}

		entry<Screen.Statistics>(metadata = navtabMetadata) { key ->
			StatisticsScreen(key.nested)
		}

		// settings
		entry<Screen.Settings.Root>(metadata = listPane("settings")) {
			SettingsScreen()
		}
		entry<Screen.Settings.Appearance>(metadata = detailPane("settings")) {
			SettingsAppearanceScreen()
		}
		entry<Screen.Settings.BottomAppBar>(metadata = detailPane("settings")) {
			BottomBarScreen()
		}
		entry<Screen.Settings.NowPlaying>(metadata = detailPane("settings")) {
			SettingsNowPlayingScreen()
		}
		entry<Screen.Settings.Playback>(metadata = detailPane("settings")) {
			SettingsPlaybackScreen()
		}
		entry<Screen.Settings.Effects>(metadata = detailPane("settings")) {
			AudioEffectsScreen()
		}
		entry<Screen.Settings.Developer>(metadata = detailPane("settings")) {
			SettingsDeveloperScreen()
		}
		entry<Screen.Settings.About>(metadata = detailPane("settings")) {
			SettingsAboutScreen()
		}
		entry<Screen.Settings.DataStorage>(metadata = detailPane("settings")) {
			SettingsDataStorageScreen()
		}
		entry<Screen.Settings.Fonts> {
			FontsScreen()
		}
		entry<Screen.Settings.Themes> {
			SettingsThemesScreen()
		}
		entry<Screen.Settings.ConnectionOptions> {
			SettingsConnectionOptionsScreen()
		}
		entry<Screen.Settings.AlternativeAddresses> {
			SettingsAlternativeAddressesScreen()
		}
		entry<Screen.Settings.CustomHeaders> {
			SettingsCustomHeadersScreen()
		}
		entry<Screen.Settings.StreamingQuality> {
			SettingsStreamingQualityScreen()
		}
		entry<Screen.Settings.DownloadQuality> {
			SettingsDownloadQualityScreen()
		}
		entry<Screen.Settings.Logs> {
			SettingsLogsScreen()
		}
		entry<Screen.Settings.AppIcon>(metadata = detailPane("settings")) {
			SettingsAppIconScreen()
		}
		entry<Screen.Settings.Equalizer> {
			SettingsEqualizerScreen()
		}
	}
}
