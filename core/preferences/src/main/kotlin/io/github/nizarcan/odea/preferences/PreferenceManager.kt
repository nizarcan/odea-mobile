/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.preferences

import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import io.github.nizarcan.odea.domain.model.DomainAlbumListType
import io.github.nizarcan.odea.domain.model.DomainArtistListType
import io.github.nizarcan.odea.domain.model.DomainPlaylistListType
import io.github.nizarcan.odea.domain.model.DomainSongListType
import io.github.nizarcan.odea.domain.model.settings.AnimationStyle
import io.github.nizarcan.odea.domain.model.settings.AppIconVariant
import io.github.nizarcan.odea.domain.model.settings.ArtistAlbumViewMode
import io.github.nizarcan.odea.domain.model.settings.BottomBarCollapseMode
import io.github.nizarcan.odea.domain.model.settings.BottomBarVisibilityMode
import io.github.nizarcan.odea.domain.model.settings.CoverArtProvidersConfig
import io.github.nizarcan.odea.domain.model.settings.CoverArtQuality
import io.github.nizarcan.odea.domain.model.settings.CoverArtShape
import io.github.nizarcan.odea.domain.model.settings.CoverArtTapAction
import io.github.nizarcan.odea.domain.model.settings.DiscordStatusType
import io.github.nizarcan.odea.domain.model.settings.DownloadDeletionType
import io.github.nizarcan.odea.domain.model.settings.DownloadStorage
import io.github.nizarcan.odea.domain.model.settings.ExplicitContentPlayback
import io.github.nizarcan.odea.domain.model.settings.FontOption
import io.github.nizarcan.odea.domain.model.settings.GridSize
import io.github.nizarcan.odea.domain.model.settings.ListViewMode
import io.github.nizarcan.odea.domain.model.settings.MarqueeSpeed
import io.github.nizarcan.odea.domain.model.settings.MiniPlayerProgressStyle
import io.github.nizarcan.odea.domain.model.settings.MiniPlayerStyle
import io.github.nizarcan.odea.domain.model.settings.NowPlayingBackgroundStyle
import io.github.nizarcan.odea.domain.model.settings.NowPlayingSliderStyle
import io.github.nizarcan.odea.domain.model.settings.OfflineMode
import io.github.nizarcan.odea.domain.model.settings.QueueInfoType
import io.github.nizarcan.odea.domain.model.settings.ReplayGainMode
import io.github.nizarcan.odea.domain.model.settings.StreamingQuality
import io.github.nizarcan.odea.domain.model.settings.Theme
import io.github.nizarcan.odea.domain.model.settings.ThemeMode
import io.github.nizarcan.odea.domain.model.settings.ToolbarPosition
import io.github.nizarcan.odea.preferences.base.BasePreferenceManager
import com.russhwolf.settings.Settings as KmpSettings

public class PreferenceManager(
	settings: KmpSettings
) : BasePreferenceManager(settings) {
	var queueInfoType by (preference(QueueInfoType.Full))
	var appIconVariant by preference(AppIconVariant.Default)
	var font by preference(FontOption.GoogleSans)
	var fontPath by preference("")
	var animationStyle by preference(AnimationStyle.Expressive)
	var nowPlayingBackgroundStyle by preference(NowPlayingBackgroundStyle.Dynamic)
	var swipeToSkip by preference(true)
	var skipBackSeconds by preference(15)
	var skipForwardSeconds by preference(30)
	var miniPlayerSwipeToDismiss by preference(true)
	var hideIfIdle by preference(true)
	var enablePredictiveBackAnimations by preference(true)
	var gridSize by preference(GridSize.TwoByTwo)
	var coverArtShape by preference(CoverArtShape.Soft)
	var artistImageShape by preference(CoverArtShape.Soft)
	var coverArtQuality by preference(CoverArtQuality.High)
	var artGridItemSize by preference(150f)
	var marqueeSpeed by preference(MarqueeSpeed.Slow)
	var alphabeticalScroll by preference(false)
	var enableRatings by preference(true)
	var lyricsAutoscroll by preference(true)
	var lyricsBeatByBeat by preference(true)
	var lyricsFakeBeatByBeat by preference(false)
	var lyricsKeepAlive by preference(true)
	var lyricsBlur by preference(false)
	var lyricsBrightInactive by preference(false)
	var enableScrobbling by preference(true)
	var scrobblePercentage by preference(.5f)
	var minDurationToScrobble by preference(30f)
	var replayGainMode by preference(ReplayGainMode.Off)
	var rgAmpGain by preference(0f)
	var ampGain by preference(0f)
	var preventClipping by preference(true)
	var gaplessPlayback by preference(true)
	var crossfadeDuration by preference(0f)
	var audioOffload by preference(false)
	var floatOutputEnabled by preference(false)

	// TODO: better names and strings for these transcoding settings
	var streamingQualityWifi by preference(StreamingQuality.Lossless)
	var streamingQualityCellular by preference(StreamingQuality.Lossless)
	var isAdvancedTranscodingActive by preference(false)
	var customMaxBitrate by preference(0)
	var customFormat by preference("")

	var downloadStorage by preference(DownloadStorage.Internal)
	var downloadQuality by preference(StreamingQuality.Lossless)
	var isAdvancedDownloadTranscodingActive by preference(false)
	var customDownloadMaxBitrate by preference(0)
	var customDownloadFormat by preference("")
	var confirmDeleteTypes by jsonPreference(
		null,
		DownloadDeletionType.entries.toSet()
	)

	fun isConfirmDeleteEnabled(type: DownloadDeletionType): Boolean {
		return confirmDeleteTypes.contains(type)
	}

	fun toggleConfirmDelete(type: DownloadDeletionType) {
		val current = confirmDeleteTypes
		confirmDeleteTypes = if (current.contains(type)) {
			current - type
		} else {
			current + type
		}
	}

	var nowPlayingToolbarPosition by preference(ToolbarPosition.Bottom)
	var nowPlayingSongInfo by preference(true)
	var nowPlayingAudiobookFileInfo by preference(false)
	var nowPlayingSliderStyle by preference(NowPlayingSliderStyle.Squiggly)
	var nowPlayingCoverArtAction by preference(CoverArtTapAction.ShowLyrics)
	var nowPlayingShowTimeRemaining by preference(false)
	var checkForUpdates by preference(true)
	var autoUpdate by preference(false)
	var explicitContentPlayback by preference(ExplicitContentPlayback.Allowed)
	var autoFillQueue by preference(false)
	var shushQueueDuplicateDialog by preference(false)

	// navigation bar settings
	var bottomBarCollapseMode by preference(BottomBarCollapseMode.OnScroll)
	var bottomBarVisibilityMode by preference(BottomBarVisibilityMode.AllScreens)
	var miniPlayerStyle by preference(MiniPlayerStyle.Detached)
	var miniPlayerProgressStyle by preference(MiniPlayerProgressStyle.Line)

	// theme related settings
	var theme by preference(Theme.getDefaultTheme())
	var themeMode by preference(ThemeMode.getDefaultMode())
	var amoled by preference(false)
	var dynamicTheming by preference(false)
	var paletteStyle by preference(PaletteStyle.TonalSpot)
	var paletteSpec by preference(ColorSpec.SpecVersion.SPEC_2025)
	var paletteAccentH by preference(0f)
	var paletteAccentS by preference(1f)
	var paletteAccentV by preference(1f)

	// sorting/view mode preferences
	var albumListViewMode by preference(ListViewMode.Grid)
	var playlistListViewMode by preference(ListViewMode.List)
	var artistListViewMode by preference(ListViewMode.List)
	var artistAlbumViewMode by preference(ArtistAlbumViewMode.Grid)

	var albumSortType by jsonPreference<DomainAlbumListType>(DomainAlbumListType.AlphabeticalByArtist)
	var albumSortReversed by preference(false)

	var songSortType by jsonPreference<DomainSongListType>(DomainSongListType.FrequentlyPlayed)
	var songSortReversed by preference(false)

	var artistSortType by preference(DomainArtistListType.AlphabeticalByName)

	var playlistSortType by preference(DomainPlaylistListType.Name)
	var playlistSortReversed by preference(false)

	// these values are bitmasks of `DomainFilter`
	var albumFilters by preference(0)
	var songFilters by preference(0)
	var artistFilters by preference(0)
	var playlistFilters by preference(0)

	var offlineMode by preference(OfflineMode.Auto)

	var enableDiscordIntegration by preference(false)
	var disableRpcWhenPowerSaving by preference(true)
	var discordAppId by preference("1554936646405984446")
	var discordStatusType by preference(DiscordStatusType.AppName)
	var discordCoverArtProviders by jsonPreference(CoverArtProvidersConfig.Default)
	var discordCoverArtApiKeyProviders by encryptedJsonPreference<Map<String, String>>(emptyMap())
}
