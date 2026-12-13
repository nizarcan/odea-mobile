/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.di

import org.koin.android.ext.koin.androidApplication
import org.koin.dsl.onClose
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import ncan.skald.domain.accounts.AccountSession
import ncan.skald.domain.model.DomainAlbumListType
import ncan.skald.domain.model.DomainArtistListType
import ncan.skald.domain.model.DomainFilter
import ncan.skald.domain.model.DomainSongListType
import ncan.skald.playback.PlayerRepository
import ncan.skald.ui.component.dialog.DeletionViewModel
import ncan.skald.ui.screen.album.viewmodel.AlbumListViewModel
import ncan.skald.ui.screen.artist.viewmodel.ArtistDetailViewModel
import ncan.skald.ui.screen.artist.viewmodel.ArtistListViewModel
import ncan.skald.ui.screen.chat.viewmodel.ChatViewModel
import ncan.skald.ui.screen.collection.viewmodel.CollectionDetailViewModel
import ncan.skald.ui.screen.genre.viewmodel.GenreListViewModel
import ncan.skald.ui.screen.login.viewmodel.LoginViewModel
import ncan.skald.ui.screen.lyrics.viewmodel.LyricsScreenViewModel
import ncan.skald.ui.screen.nowPlaying.viewmodel.NowPlayingViewModel
import ncan.skald.ui.screen.playlist.viewmodel.PlaylistCreateDialogViewModel
import ncan.skald.ui.screen.playlist.viewmodel.PlaylistListViewModel
import ncan.skald.ui.screen.playlist.viewmodel.PlaylistUpdateDialogViewModel
import ncan.skald.ui.screen.queue.viewmodel.QueueViewModel
import ncan.skald.ui.screen.radio.viewmodel.RadioCreateDialogViewModel
import ncan.skald.ui.screen.radio.viewmodel.RadioListViewModel
import ncan.skald.ui.screen.radio.viewmodel.RadioUpdateDialogViewModel
import ncan.skald.ui.screen.search.viewmodel.SearchViewModel
import ncan.skald.ui.screen.settings.viewmodel.CoverArtProvidersViewModel
import ncan.skald.ui.screen.settings.viewmodel.LyricsPriorityViewModel
import ncan.skald.ui.screen.settings.viewmodel.NavtabsViewModel
import ncan.skald.ui.screen.settings.viewmodel.SettingsDataStorageViewModel
import ncan.skald.ui.screen.share.viewmodel.ShareDialogViewModel
import ncan.skald.ui.screen.share.viewmodel.ShareListViewModel
import ncan.skald.ui.screen.song.viewmodel.SongDetailViewModel
import ncan.skald.ui.screen.song.viewmodel.SongListViewModel
import ncan.skald.ui.screen.stats.viewmodel.StatisticsViewModel
import ncan.skald.ui.viewmodel.RootViewModel
import ncan.skald.util.network.SkaldDnsResolver

val viewModelModule = module {
	scope<AccountSession> {
	scoped<PlayerRepository> {
		PlayerRepository(
			application = androidApplication(),
			stateRepository = get(),
			songRepository = get(),
			albumDao = get(),
			downloadManager = get(),
			sessionManager = get(),
			preferenceManager = get(),
			snackBarManager = get(),
			audioGainManager = get(),
			streamCacheManager = get(),
			connectivityManager = get(),
			progressRepository = get(),
			audiobookChapterRepository = get(),
			accountSession = get()
		)
	}.onClose { it?.close() }

	viewModel { (artistId: String) ->
		ArtistDetailViewModel(
			artistId = artistId,
			repository = get(),
			artistRepository = get(),
			songRepository = get(),
			albumRepository = get(),
			artistDao = get(),
			albumDao = get(),
			reachability = get()
		)
	}

	viewModel { (songId: String?) ->
		LyricsScreenViewModel(
			songId = songId,
			repository = get()
		)
	}

	viewModel { (songIds: List<String>, playlistToExclude: String?) ->
		PlaylistUpdateDialogViewModel(
			songIds = songIds,
			playlistToExclude = playlistToExclude,
			sessionManager = get(),
			snackBarManager = get()
		)
	}

	viewModel { params ->
		AlbumListViewModel(
			initialListType = params.getOrNull<DomainAlbumListType>(),
			initialFilters = params.getOrNull<Set<DomainFilter>>(),
			repository = get(),
			sessionManager = get(),
			preferenceManager = get()
		)
	}
	viewModel { params ->
		SongListViewModel(
			initialListType = params.getOrNull<DomainSongListType>(),
			initialFilters = params.getOrNull<Set<DomainFilter>>(),
			repository = get(),
			sessionManager = get(),
			preferenceManager = get(),
			reachability = get()
		)
	}
	viewModel { params ->
		ArtistListViewModel(
			initialListType = params.getOrNull<DomainArtistListType>(),
			initialFilters = params.getOrNull<Set<DomainFilter>>(),
			repository = get(),
			albumDao = get(),
			sessionManager = get(),
			preferenceManager = get()
		)
	}
	viewModelOf(::SearchViewModel)
	viewModelOf(::GenreListViewModel)
	viewModelOf(::RadioListViewModel)
	viewModelOf(::RadioCreateDialogViewModel)
	viewModel { params ->
		RadioUpdateDialogViewModel(
			initialRadio = params.get(),
			sessionManager = get()
		)
	}
	viewModelOf(::PlaylistListViewModel)
	viewModelOf(::QueueViewModel)
	viewModelOf(::ShareListViewModel)
	viewModelOf(::DeletionViewModel)
	viewModelOf(::ShareDialogViewModel)
	viewModel { (songIds: List<String>) ->
		PlaylistCreateDialogViewModel(
			songIds = songIds,
			playlistDao = get(),
			songDao = get(),
			syncManager = get(),
			sessionManager = get(),
			snackBarManager = get()
		)
	}
	viewModel { params ->
		CollectionDetailViewModel(
			collectionId = params.get(),
			repository = get(),
			songRepository = get(),
			albumRepository = get(),
			sessionManager = get(),
			snackBarManager = get(),
			reachability = get()
		)
	}
	viewModel { params ->
		SongDetailViewModel(
			songId = params.get(),
			repository = get()
		)
	}
	viewModelOf(::SettingsDataStorageViewModel)
	viewModel { params ->
		NowPlayingViewModel(
			player = params.get(),
			songRepository = get()
		)
	}
	viewModelOf(::NavtabsViewModel)
	viewModelOf(::CoverArtProvidersViewModel)
	viewModelOf(::LyricsPriorityViewModel)
	viewModelOf(::RootViewModel)
	viewModelOf(::StatisticsViewModel)
	viewModelOf(::ChatViewModel)
	viewModelOf(::LoginViewModel)
	}
}
