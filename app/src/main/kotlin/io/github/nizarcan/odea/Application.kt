/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.russhwolf.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.GlobalContext
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import io.github.nizarcan.odea.di.ActivityProvider
import io.github.nizarcan.odea.di.initKoin
import io.github.nizarcan.odea.domain.accounts.AccountSessions
import io.github.nizarcan.odea.domain.accounts.AndroidAccountMigration
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.domain.accounts.LegacyAccountMigration
import io.github.nizarcan.odea.domain.accounts.SettingsAccountKeyValueStore
import io.github.nizarcan.odea.domain.update.AppUpdater
import kotlin.system.exitProcess

class Application : android.app.Application(), SingletonImageLoader.Factory {
	override fun newImageLoader(context: Context): ImageLoader {
		return runCatching {
			GlobalContext.get()
				.get<AccountSessions>()
				.current.value.scope.get<ImageLoader>()
		}.getOrElse {
			ImageLoader.Builder(context).build()
		}
	}
	override fun onCreate() {
		super.onCreate()

		if (isAuxiliaryProcess()) {
			return
		}

		Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
			try {
				val intent = Intent(this, CrashActivity::class.java).apply {
					putExtra("stacktrace", throwable.stackTraceToString())
					flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
				}
				startActivity(intent)
			} catch (e: Exception) {
				Log.e("Application", "failed to start CrashActivity", e)
			} finally {
				exitProcess(1)
			}
		}

		runAccountMigration()

		initKoin {
			modules(module(createdAtStart = true) {
				singleOf(::ActivityProvider)
			})
			androidContext(this@Application)
			workManagerFactory()
			if (BuildConfig.DEBUG) {
				androidLogger()
			}
		}

		// Defer background update scheduling off the main thread during cold start
		CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
			runCatching { GlobalContext.get().get<AppUpdater>().scheduleBackgroundUpdates() }
				.onFailure { Log.e("Application", "couldn't schedule app updates", it) }
		}
	}

	private fun runAccountMigration() {
		try {
			val settings = Settings()
			if (settings.getBoolean(KEY_ACCOUNT_MIGRATION_DONE, false)) {
				return
			}

			val store = SettingsAccountKeyValueStore(settings)
			val outcome = LegacyAccountMigration(store).run()
			val accountStore = AccountStore(store)
			val accounts = accountStore.accounts
			val firstAccount = outcome?.account ?: accounts.firstOrNull()

			deleteDatabase("downloads.db")

			// the file moves are idempotent, so a previous run that stopped after rewriting the
			// settings still finishes here instead of losing the database or the downloads
			if (firstAccount != null) {
				AndroidAccountMigration.migrate(
					context = this,
					accountId = firstAccount.id,
					accountIds = accounts.map { it.id }.toSet()
				)
			}

			settings.putBoolean(KEY_ACCOUNT_MIGRATION_DONE, true)

			if (outcome != null) {
				Log.i("Application", "Migrated the single account to account ${outcome.account.id}")
			}
		} catch (e: Exception) {
			Log.e("Application", "Account migration failed", e)
		}
	}

	private companion object {
		const val KEY_ACCOUNT_MIGRATION_DONE = "odea_account_migration_v1_done"
	}

	private fun isAuxiliaryProcess(): Boolean {
		val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			getProcessName()
		} else {
			val pid = android.os.Process.myPid()
			val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
			am.runningAppProcesses?.find { it.pid == pid }?.processName
		}
		return processName?.endsWith(":crash") == true
	}
}
