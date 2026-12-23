/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.testing

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.russhwolf.settings.Settings
import dev.zt64.subsonic.client.SubsonicAuth
import dev.zt64.subsonic.client.SubsonicClient
import io.github.nizarcan.odea.database.CacheDatabase
import io.github.nizarcan.odea.domain.accounts.Account
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.domain.accounts.SettingsAccountKeyValueStore
import io.github.nizarcan.odea.domain.manager.session.PlaylistVisibility
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.SessionState
import io.github.nizarcan.odea.domain.repository.DbRepository
import io.github.nizarcan.odea.domain.repository.ProgressRepository
import io.github.nizarcan.odea.domain.server.AuthMethod
import io.github.nizarcan.odea.domain.server.MusicServer
import io.github.nizarcan.odea.domain.server.MusicServerFactory
import io.github.nizarcan.odea.domain.server.navidrome.NavidromeMusicServer
import io.github.nizarcan.odea.domain.server.navidrome.api.NavidromeClient
import io.github.nizarcan.odea.domain.server.subsonic.SubsonicMusicServer
import io.github.nizarcan.odea.domain.sync.SyncActionProcessor
import io.github.nizarcan.odea.domain.sync.SyncCoordinator
import io.github.nizarcan.odea.preferences.AccountPreferences
import io.github.nizarcan.odea.preferences.PreferenceManager
import kotlinx.coroutines.Dispatchers
import org.koin.core.KoinApplication
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class SyncTestEnvironment(
	val server: FakeSubsonicServer = FakeSubsonicServer(),
	navidrome: Boolean = true,
	musicServer: MusicServer? = null
) : AutoCloseable {
	val database: CacheDatabase
	val sessionManager: SessionManager
	val preferenceManager: PreferenceManager
	val accountPreferences: AccountPreferences
	val playlistVisibility: PlaylistVisibility
	val dbRepository: DbRepository
	val syncCoordinator: SyncCoordinator
	val signInRequests: List<String>

	@Volatile
	var createdServers = 0
		private set

	private val koinApplication: KoinApplication
	private val accountSession: AccountSession
	private val closed = AtomicBoolean(false)

	private class ScopeMarker

	init {
		val settings = InMemorySettings()
		val instance = instanceCounter.incrementAndGet()
		val accountId = "sync-test-$instance"

		val accountStore = AccountStore(SettingsAccountKeyValueStore(settings))
		accountStore.setAccounts(
			listOf(
				Account(
					id = accountId,
					authMethodName = AuthMethod.Token.name,
					instanceUrl = BASE_URL,
					username = USERNAME,
					label = "Sync Test $instance"
				)
			)
		)
		accountStore.setActiveAccountId(accountId)
		settings.putString(accountStore.credentialKey(accountId, "instanceUrl"), BASE_URL)
		settings.putString(
			accountStore.credentialKey(accountId, "authMethod"),
			AuthMethod.Token.name
		)
		settings.putString(accountStore.credentialKey(accountId, "username"), USERNAME)
		settings.putString(accountStore.credentialKey(accountId, "password"), "enc:v1:x")

		koinApplication = koinApplication {
			modules(
				module {
					scope<AccountSession> {
						scoped { ScopeMarker() }
					}
				}
			)
		}
		val scope = koinApplication.koin.createScope<AccountSession>("sync-test-scope-$instance")
		accountSession = AccountSession(accountId, scope).also { scope.declare(it) }

		val serverUnderTest = musicServer ?: createMusicServer(server, navidrome)
		val factory = MusicServerFactory { _, _ ->
			createdServers++
			serverUnderTest
		}

		database = Room.inMemoryDatabaseBuilder<CacheDatabase> {
			Class.forName("io.github.nizarcan.odea.database.CacheDatabase_Impl")
				.getDeclaredConstructor()
				.newInstance() as CacheDatabase
		}
			.setDriver(BundledSQLiteDriver())
			.setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
			.setQueryCoroutineContext(Dispatchers.IO)
			.build()

		accountPreferences = AccountPreferences(
			settings = settings,
			accountKeyPrefix = accountStore.preferenceKeyPrefix(accountId)
		)

		preferenceManager = PreferenceManager(settings)
		sessionManager = SessionManager(
			settings = settings,
			preferenceManager = preferenceManager,
			accountStore = accountStore,
			serverFactory = factory,
			accountSession = accountSession
		)

		playlistVisibility = PlaylistVisibility(sessionManager, accountPreferences)

		awaitInitialLogin()
		signInRequests = server.requests.map { it.endpoint }
		server.resetRequests()

		val progressRepository = ProgressRepository(
			database = database,
			albumDao = database.albumDao(),
			audiobookDao = database.audiobookDao(),
			sessionManager = sessionManager
		)

		dbRepository = DbRepository(
			database = database,
			albumDao = database.albumDao(),
			playlistDao = database.playlistDao(),
			songDao = database.songDao(),
			genreDao = database.genreDao(),
			artistDao = database.artistDao(),
			radioDao = database.radioDao(),
			lyricDao = database.lyricDao(),
			syncDao = database.syncActionDao(),
			sessionManager = sessionManager,
			progressRepository = progressRepository,
			audiobookDao = database.audiobookDao(),
			accountPreferences = accountPreferences
		)

		syncCoordinator = SyncCoordinator(
			repository = dbRepository,
			actionProcessor = SyncActionProcessor(
				database = database,
				syncDao = database.syncActionDao(),
				playlistDao = database.playlistDao(),
				sessionManager = sessionManager,
				progressRepository = progressRepository
			),
			accountPreferences = accountPreferences,
			sessionManager = sessionManager
		)
	}

	private fun awaitInitialLogin() {
		val deadline = System.nanoTime() + LOGIN_WAIT_NANOS
		while (System.nanoTime() < deadline) {
			when (val state = sessionManager.sessionState.value) {
				is SessionState.Authenticated -> if (state.serverInfo != null) return
				SessionState.Unauthenticated -> return
			}
			Thread.sleep(2)
		}
	}

	override fun close() {
		if (!closed.compareAndSet(false, true)) return
		runCatching { syncCoordinator.close() }
		runCatching { sessionManager.close() }
		runCatching { accountSession.scope.close() }
		runCatching { koinApplication.close() }
		runCatching { database.close() }
	}

	private fun createMusicServer(server: FakeSubsonicServer, navidrome: Boolean): MusicServer {
		val subsonicClient = SubsonicClient(
			baseUrl = BASE_URL,
			auth = SubsonicAuth.Token(USERNAME, PASSWORD),
			client = "Odea",
			engine = server.engine
		)
		val subsonic = SubsonicMusicServer(client = subsonicClient, username = USERNAME)
		if (!navidrome) return subsonic

		return NavidromeMusicServer(
			delegate = subsonic,
			subsonicShares = subsonic,
			bulkSongs = subsonic,
			navidrome = NavidromeClient(
				baseUrl = BASE_URL,
				username = USERNAME,
				password = PASSWORD,
				engine = server.engine
			),
			baseUrl = BASE_URL,
			username = USERNAME
		)
	}

	private class InMemorySettings : Settings {
		private val values = ConcurrentHashMap<String, Any>()

		override val keys: Set<String>
			get() = values.keys.toSet()

		override val size: Int
			get() = values.size

		override fun clear() {
			values.clear()
		}

		override fun remove(key: String) {
			values.remove(key)
		}

		override fun hasKey(key: String): Boolean = values.containsKey(key)

		override fun putInt(key: String, value: Int) {
			values[key] = value
		}

		override fun getInt(key: String, defaultValue: Int): Int =
			values[key] as? Int ?: defaultValue

		override fun getIntOrNull(key: String): Int? = values[key] as? Int

		override fun putLong(key: String, value: Long) {
			values[key] = value
		}

		override fun getLong(key: String, defaultValue: Long): Long =
			values[key] as? Long ?: defaultValue

		override fun getLongOrNull(key: String): Long? = values[key] as? Long

		override fun putString(key: String, value: String) {
			values[key] = value
		}

		override fun getString(key: String, defaultValue: String): String =
			values[key] as? String ?: defaultValue

		override fun getStringOrNull(key: String): String? = values[key] as? String

		override fun putFloat(key: String, value: Float) {
			values[key] = value
		}

		override fun getFloat(key: String, defaultValue: Float): Float =
			values[key] as? Float ?: defaultValue

		override fun getFloatOrNull(key: String): Float? = values[key] as? Float

		override fun putDouble(key: String, value: Double) {
			values[key] = value
		}

		override fun getDouble(key: String, defaultValue: Double): Double =
			values[key] as? Double ?: defaultValue

		override fun getDoubleOrNull(key: String): Double? = values[key] as? Double

		override fun putBoolean(key: String, value: Boolean) {
			values[key] = value
		}

		override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
			values[key] as? Boolean ?: defaultValue

		override fun getBooleanOrNull(key: String): Boolean? = values[key] as? Boolean
	}

	private companion object {
		val instanceCounter = AtomicLong()
		const val BASE_URL = "http://navidrome.test"
		const val USERNAME = "tester"
		const val PASSWORD = ""
		const val LOGIN_WAIT_NANOS = 5_000_000_000L
	}
}
