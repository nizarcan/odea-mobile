/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.di

import org.koin.core.module.dsl.scopedOf
import org.koin.dsl.module
import org.koin.dsl.onClose
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.repository.AlbumRepository
import io.github.nizarcan.odea.domain.repository.ArtistRepository
import io.github.nizarcan.odea.domain.repository.AuthorRepository
import io.github.nizarcan.odea.domain.repository.BookRepository
import io.github.nizarcan.odea.domain.repository.HomeRepository
import io.github.nizarcan.odea.domain.repository.SeriesRepository
import io.github.nizarcan.odea.domain.repository.AudiobookChapterRepository
import io.github.nizarcan.odea.domain.repository.CollectionRepository
import io.github.nizarcan.odea.domain.repository.DbRepository
import io.github.nizarcan.odea.domain.repository.GenreRepository
import io.github.nizarcan.odea.domain.repository.LyricsRepository
import io.github.nizarcan.odea.domain.repository.PlayerStateRepository
import io.github.nizarcan.odea.domain.repository.PlaylistRepository
import io.github.nizarcan.odea.domain.repository.ProgressRepository
import io.github.nizarcan.odea.domain.repository.RadioRepository
import io.github.nizarcan.odea.domain.repository.SearchRepository
import io.github.nizarcan.odea.domain.repository.ShareRepository
import io.github.nizarcan.odea.domain.repository.SongRepository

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
