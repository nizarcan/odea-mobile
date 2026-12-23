/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.di

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.extractor.metadata.icy.IcyHeaders
import okhttp3.OkHttpClient
import org.koin.core.module.dsl.scopedOf
import org.koin.core.module.dsl.singleOf
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.dsl.onClose
import io.github.nizarcan.odea.discord.CoverArtUploadManager
import io.github.nizarcan.odea.domain.accounts.AccountManager
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.accounts.AccountSessions
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.domain.download.DownloadProcessor
import io.github.nizarcan.odea.domain.manager.playback.AudioGainManager
import io.github.nizarcan.odea.domain.manager.playback.EqualizerManager
import io.github.nizarcan.odea.domain.manager.playback.SleepTimerManager
import io.github.nizarcan.odea.playback.exoplayer.impl.cache.StreamCache
import io.github.nizarcan.odea.playback.exoplayer.impl.cache.StreamCacheManager
import io.github.nizarcan.odea.domain.manager.runtime.NotificationManager
import io.github.nizarcan.odea.domain.manager.runtime.PermissionManager
import io.github.nizarcan.odea.preferences.AccountPreferences
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.manager.runtime.StorageManager
import io.github.nizarcan.odea.domain.manager.session.connectivity.ConnectivityManager
import io.github.nizarcan.odea.domain.manager.session.connectivity.ReachabilityFlow
import io.github.nizarcan.odea.domain.manager.session.DownloadManager
import io.github.nizarcan.odea.domain.manager.session.LoginManager
import io.github.nizarcan.odea.domain.manager.session.PlaylistVisibility
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.SyncManager
import io.github.nizarcan.odea.domain.manager.ui.AppIconManager
import io.github.nizarcan.odea.domain.manager.ui.LinkManager
import io.github.nizarcan.odea.domain.manager.ui.LogManager
import io.github.nizarcan.odea.domain.manager.ui.ShareManager
import io.github.nizarcan.odea.domain.manager.ui.SnackBarManager
import io.github.nizarcan.odea.domain.server.MultipleMusicServerFactory
import io.github.nizarcan.odea.domain.server.MusicServerFactory
import io.github.nizarcan.odea.domain.server.audiobookshelf.AudiobookshelfMusicServerFactory
import io.github.nizarcan.odea.domain.server.jellyfin.JellyfinMusicServerFactory
import io.github.nizarcan.odea.domain.server.navidrome.NavidromeMusicServerFactory
import io.github.nizarcan.odea.domain.server.subsonic.SubsonicMusicServerFactory
import io.github.nizarcan.odea.domain.sync.SyncActionProcessor
import io.github.nizarcan.odea.domain.sync.SyncCoordinator
import io.github.nizarcan.odea.domain.update.AppUpdater
import io.github.nizarcan.odea.playback.exoplayer.ExoStateHolder
import io.github.nizarcan.odea.playback.exoplayer.impl.cache.OdeaDataSource.OdeaDataSourceFactory
import io.github.nizarcan.odea.util.network.OdeaDnsResolver
import io.github.nizarcan.odea.util.network.createOkHttpClient
import io.github.nizarcan.odea.util.network.getProxyUrlOrNull

private const val PLAYBACK_HTTP_CLIENT = "playback-http"

val managerModule = module {
	// process wide managers: no account state, or state that must survive a switch
	singleOf(::AccountManager)
	singleOf(::AppIconManager)
	singleOf(::AppUpdater)
	singleOf(::ConnectivityManager)
	singleOf(::EqualizerManager)
	singleOf(::LinkManager)
	singleOf(::LogManager)
	singleOf(::NotificationManager)
	singleOf(::PermissionManager)
	singleOf(::ShareManager)
	singleOf(::SnackBarManager)
	singleOf(::CoilCaches)
	singleOf(::StreamCache)

	single {
		AccountSessions(
			koin = getKoin(),
			accountStore = get()
		)
	}
	single {
		PreferenceManager(settings = get())
	}

	scope<AccountSession> {
		scoped {
			AccountPreferences(
				settings = get(),
				accountKeyPrefix = get<AccountStore>()
					.preferenceKeyPrefix(get<AccountSession>().accountId)
			)
		}
		scopedOf(::AudioGainManager)
		scoped { get<AccountSession>().track(CoverArtUploadManager(get(), get(), get(), get(), get())) }
			.onClose { it?.close() }
		scoped {
			get<AccountSession>().track(
				DownloadManager(
					downloadDao = get(),
					songDao = get(),
					storageManager = get(),
					notificationManager = get(),
					sessionManager = get(),
					context = get(),
					accountSession = get()
				)
			)
		}.onClose { it?.close() }
		scopedOf(::DownloadProcessor).onClose { it?.close() }
		scopedOf(::LoginManager).onClose { it?.close() }
		scopedOf(::ReachabilityFlow).onClose { it?.close() }
		scopedOf(::SessionManager).onClose { it?.close() }
		scopedOf(::PlaylistVisibility)
		scopedOf(::SleepTimerManager).onClose { it?.close() }
		scopedOf(::StorageManager)
		scopedOf(::StreamCacheManager)
		scopedOf(::AudiobookshelfMusicServerFactory).onClose { it?.close() }
		scopedOf(::JellyfinMusicServerFactory)
		scopedOf(::NavidromeMusicServerFactory).onClose { it?.close() }
		scopedOf(::SubsonicMusicServerFactory).onClose { it?.close() }
		scoped<MusicServerFactory> {
			MultipleMusicServerFactory(
				navidromeFactory = get(),
				subsonicFactory = get(),
				jellyfinFactory = get(),
				audiobookshelfFactory = get()
			)
		}
		scopedOf(::SyncActionProcessor)
		scopedOf(::SyncCoordinator).onClose { it?.close() }
		scoped {
			get<AccountSession>().track(
				SyncManager(
					context = get(),
					syncDao = get(),
					albumDao = get(),
					sessionManager = get(),
					accountPreferences = get(),
					preferenceManager = get(),
					progressRepository = get(),
					accountSession = get()
				)
			)
		}.onClose { it?.close() }
		scoped(named(PLAYBACK_HTTP_CLIENT)) {
			val accountPreferences: AccountPreferences = get()

			// TODO: figure out why KtorDataSource causes #650
			createOkHttpClient(
				proxyUrl = accountPreferences.proxyUrl.getProxyUrlOrNull(),
				trustAllCerts = accountPreferences.dangerousSslNoopEnabled,
				dnsResolver = get<OdeaDnsResolver>(),
				customHeaders = accountPreferences.customHeadersMap()
			)
		}
		scoped<() -> DataSource.Factory> {
			@OptIn(UnstableApi::class)
			val factory = OkHttpDataSource.Factory(
				get<OkHttpClient>(named(PLAYBACK_HTTP_CLIENT))
			).setDefaultRequestProperties(
				mapOf(
					IcyHeaders.REQUEST_HEADER_ENABLE_METADATA_NAME to
						IcyHeaders.REQUEST_HEADER_ENABLE_METADATA_VALUE
				)
			)
			val provider: () -> DataSource.Factory = { factory }
			provider
		}
		scoped {
			OdeaDataSourceFactory(
				downloadManager = get(),
				sessionManager = get(),
				streamCacheManager = get(),
				preferenceManager = get(),
				connectivityManager = get(),
				upstreamFactoryProvider = get()
			)
		}
		scopedOf(::OdeaDnsResolver).onClose { it?.close() }
		scopedOf(::ExoStateHolder).onClose { it?.close() }
	}
}
