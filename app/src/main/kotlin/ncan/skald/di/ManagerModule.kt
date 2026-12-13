/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.di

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
import ncan.skald.discord.CoverArtUploadManager
import ncan.skald.domain.accounts.AccountManager
import ncan.skald.domain.accounts.AccountSession
import ncan.skald.domain.accounts.AccountSessions
import ncan.skald.domain.accounts.AccountStore
import ncan.skald.domain.download.DownloadProcessor
import ncan.skald.domain.manager.playback.AudioGainManager
import ncan.skald.domain.manager.playback.EqualizerManager
import ncan.skald.domain.manager.playback.SleepTimerManager
import ncan.skald.playback.exoplayer.impl.cache.StreamCache
import ncan.skald.playback.exoplayer.impl.cache.StreamCacheManager
import ncan.skald.domain.manager.runtime.NotificationManager
import ncan.skald.domain.manager.runtime.PermissionManager
import ncan.skald.preferences.AccountPreferences
import ncan.skald.preferences.PreferenceManager
import ncan.skald.domain.manager.runtime.StorageManager
import ncan.skald.domain.manager.session.connectivity.ConnectivityManager
import ncan.skald.domain.manager.session.connectivity.ReachabilityFlow
import ncan.skald.domain.manager.session.DownloadManager
import ncan.skald.domain.manager.session.LoginManager
import ncan.skald.domain.manager.session.SessionManager
import ncan.skald.domain.manager.session.SyncManager
import ncan.skald.domain.manager.ui.AppIconManager
import ncan.skald.domain.manager.ui.LinkManager
import ncan.skald.domain.manager.ui.LogManager
import ncan.skald.domain.manager.ui.ShareManager
import ncan.skald.domain.manager.ui.SnackBarManager
import ncan.skald.domain.server.MultipleMusicServerFactory
import ncan.skald.domain.server.MusicServerFactory
import ncan.skald.domain.server.audiobookshelf.AudiobookshelfMusicServerFactory
import ncan.skald.domain.server.jellyfin.JellyfinMusicServerFactory
import ncan.skald.domain.server.navidrome.NavidromeMusicServerFactory
import ncan.skald.domain.server.subsonic.SubsonicMusicServerFactory
import ncan.skald.domain.sync.SyncActionProcessor
import ncan.skald.domain.sync.SyncCoordinator
import ncan.skald.domain.update.AppUpdater
import ncan.skald.playback.exoplayer.ExoStateHolder
import ncan.skald.playback.exoplayer.impl.cache.SkaldDataSource.SkaldDataSourceFactory
import ncan.skald.util.network.SkaldDnsResolver
import ncan.skald.util.network.createOkHttpClient
import ncan.skald.util.network.getProxyUrlOrNull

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
		scopedOf(::SyncCoordinator)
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
				dnsResolver = get<SkaldDnsResolver>(),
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
			SkaldDataSourceFactory(
				downloadManager = get(),
				sessionManager = get(),
				streamCacheManager = get(),
				preferenceManager = get(),
				connectivityManager = get(),
				upstreamFactoryProvider = get()
			)
		}
		scopedOf(::SkaldDnsResolver).onClose { it?.close() }
		scopedOf(::ExoStateHolder).onClose { it?.close() }
	}
}
