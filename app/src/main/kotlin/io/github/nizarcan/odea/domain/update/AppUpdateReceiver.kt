/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import io.github.nizarcan.odea.BuildConfig
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Receives [PackageInstaller] session results for self updates, and [Intent.ACTION_MY_PACKAGE_REPLACED]
 * once the new version is in place. Only declared in the manifest of the default flavor.
 */
class AppUpdateReceiver : BroadcastReceiver(), KoinComponent {
	companion object {
		val ACTION_INSTALL_STATUS = "${BuildConfig.APPLICATION_ID}.action.UPDATE_INSTALL_STATUS"
		const val EXTRA_VERSION = "version"
	}

	private val appUpdater: AppUpdater by inject()

	override fun onReceive(context: Context, intent: Intent) {
		when (intent.action) {
			ACTION_INSTALL_STATUS -> {
				val version = intent.getStringExtra(EXTRA_VERSION)
				when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
					PackageInstaller.STATUS_PENDING_USER_ACTION -> appUpdater.onUserActionRequired(
						confirmIntent = IntentCompat.getParcelableExtra(
							intent,
							Intent.EXTRA_INTENT,
							Intent::class.java
						),
						version = version
					)

					// a successful self update kills this process, so this is rarely delivered
					PackageInstaller.STATUS_SUCCESS -> Unit

					else -> appUpdater.onInstallFailed(
						status = status,
						message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
					)
				}
			}

			Intent.ACTION_MY_PACKAGE_REPLACED -> appUpdater.onPackageReplaced()
		}
	}
}
