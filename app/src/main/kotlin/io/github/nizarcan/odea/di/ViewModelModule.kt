/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.di

import org.koin.android.ext.koin.androidApplication
import org.koin.dsl.onClose
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.model.DomainAlbumListType
import io.github.nizarcan.odea.domain.model.DomainArtistListType
import io.github.nizarcan.odea.domain.model.DomainFilter
import io.github.nizarcan.odea.domain.model.DomainSongListType
import io.github.nizarcan.odea.playback.PlayerRepository
import io.github.nizarcan.odea.ui.component.dialog.DeletionViewModel
import io.github.nizarcan.odea.ui.screen.album.viewmodel.AlbumListViewModel
import io.github.nizarcan.odea.ui.screen.artist.viewmodel.ArtistDetailViewModel
import io.github.nizarcan.odea.ui.screen.artist.viewmodel.ArtistListViewModel
import io.github.nizarcan.odea.ui.screen.chat.viewmodel.ChatViewModel
import io.github.nizarcan.odea.ui.screen.collection.viewmodel.CollectionDetailViewModel
import io.github.nizarcan.odea.ui.screen.genre.viewmodel.GenreListViewModel
import io.github.nizarcan.odea.ui.screen.login.viewmodel.LoginViewModel
import io.github.nizarcan.odea.ui.screen.lyrics.viewmodel.LyricsScreenViewModel
import io.github.nizarcan.odea.ui.screen.nowPlaying.viewmodel.NowPlayingViewModel
import io.github.nizarcan.odea.ui.screen.playlist.viewmodel.PlaylistCreateDialogViewModel
import io.github.nizarcan.odea.ui.screen.playlist.viewmodel.PlaylistListViewModel
import io.github.nizarcan.odea.ui.screen.playlist.viewmodel.PlaylistUpdateDialogViewModel
import io.github.nizarcan.odea.ui.screen.queue.viewmodel.QueueViewModel
import io.github.nizarcan.odea.ui.screen.radio.viewmodel.RadioCreateDialogViewModel
import io.github.nizarcan.odea.ui.screen.radio.viewmodel.RadioListViewModel
import io.github.nizarcan.odea.ui.screen.radio.viewmodel.RadioUpdateDialogViewModel
import io.github.nizarcan.odea.ui.screen.search.viewmodel.SearchViewModel
import io.github.nizarcan.odea.ui.screen.settings.viewmodel.CoverArtProvidersViewModel
import io.github.nizarcan.odea.ui.screen.settings.viewmodel.LyricsPriorityViewModel
import io.github.nizarcan.odea.ui.screen.settings.viewmodel.NavtabsViewModel
import io.github.nizarcan.odea.ui.screen.settings.viewmodel.SettingsDataStorageViewModel
import io.github.nizarcan.odea.ui.screen.share.viewmodel.ShareDialogViewModel
import io.github.nizarcan.odea.ui.screen.share.viewmodel.ShareListViewModel
import io.github.nizarcan.odea.ui.screen.song.viewmodel.SongDetailViewModel
import io.github.nizarcan.odea.ui.screen.song.viewmodel.SongListViewModel
import io.github.nizarcan.odea.ui.screen.stats.viewmodel.StatisticsViewModel
import io.github.nizarcan.odea.ui.viewmodel.RootViewModel
import io.github.nizarcan.odea.util.network.OdeaDnsResolver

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
			playlistRepository = get(),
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
