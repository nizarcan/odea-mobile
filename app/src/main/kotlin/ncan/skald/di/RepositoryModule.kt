/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.di

import org.koin.core.module.dsl.scopedOf
import org.koin.dsl.module
import org.koin.dsl.onClose
import ncan.skald.domain.accounts.AccountSession
import ncan.skald.domain.repository.AlbumRepository
import ncan.skald.domain.repository.ArtistRepository
import ncan.skald.domain.repository.AuthorRepository
import ncan.skald.domain.repository.BookRepository
import ncan.skald.domain.repository.HomeRepository
import ncan.skald.domain.repository.SeriesRepository
import ncan.skald.domain.repository.AudiobookChapterRepository
import ncan.skald.domain.repository.CollectionRepository
import ncan.skald.domain.repository.DbRepository
import ncan.skald.domain.repository.GenreRepository
import ncan.skald.domain.repository.LyricsRepository
import ncan.skald.domain.repository.PlayerStateRepository
import ncan.skald.domain.repository.PlaylistRepository
import ncan.skald.domain.repository.ProgressRepository
import ncan.skald.domain.repository.RadioRepository
import ncan.skald.domain.repository.SearchRepository
import ncan.skald.domain.repository.ShareRepository
import ncan.skald.domain.repository.SongRepository

val repositoryModule = module {
	scope<AccountSession> {
		scopedOf(::AlbumRepository)
		scopedOf(::ArtistRepository)
		scopedOf(::AudiobookChapterRepository)
		scopedOf(::BookRepository).onClose { it?.close() }
		scopedOf(::SeriesRepository).onClose { it?.close() }
		scopedOf(::AuthorRepository).onClose { it?.close() }
		scopedOf(::HomeRepository)
		scopedOf(::CollectionRepository)
		scopedOf(::DbRepository)
		scopedOf(::GenreRepository)
		scopedOf(::LyricsRepository).onClose { it?.close() }
		scopedOf(::PlayerStateRepository)
		scopedOf(::PlaylistRepository)
		scopedOf(::ProgressRepository)
		scopedOf(::RadioRepository)
		scopedOf(::SearchRepository)
		scopedOf(::ShareRepository)
		scopedOf(::SongRepository)
	}
}
