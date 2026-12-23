/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import androidx.core.content.getSystemService
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import io.github.nizarcan.odea.BuildConfig
import io.github.nizarcan.odea.domain.manager.runtime.NotificationIds
import io.github.nizarcan.odea.domain.manager.runtime.NotificationManager
import io.github.nizarcan.odea.domain.work.AppUpdateWorker
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.util.Logger
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@Serializable
data class AppRelease(
	@SerialName("tag_name") val tag: String,
	@SerialName("html_url") val url: String,
	@SerialName("body") val body: String = "",
	@SerialName("draft") val draft: Boolean = false,
	@SerialName("prerelease") val prerelease: Boolean = false,
	@SerialName("assets") val assets: List<Asset> = emptyList()
) {
	@Serializable
	data class Asset(
		@SerialName("name") val name: String,
		@SerialName("browser_download_url") val downloadUrl: String,
		@SerialName("size") val size: Long = 0,
		/** `sha256:<hex>`, provided by GitHub for every release asset */
		@SerialName("digest") val digest: String? = null
	)

	val apk: Asset?
		get() = assets.firstOrNull { it.name == AppUpdater.APK_ASSET_NAME }
}

sealed interface UpdateInstallState {
	data object Idle : UpdateInstallState
	data class Downloading(val progress: Float) : UpdateInstallState

	/** The session was committed and the system installer is running or waiting for the user. */
	data object Installing : UpdateInstallState
	data class Failed(val reason: String?) : UpdateInstallState
}

class UpdateException(message: String) : IOException(message)

/**
 * Updates Odea from the latest stable GitHub release.
 *
 * The APK is downloaded to the cache, checked against the digest GitHub publishes for the asset
 * and against the installed package, then handed to [PackageInstaller]. On Android 12+ with the
 * "install unknown apps" permission granted, a self update needs no confirmation, so background
 * updates install silently while Odea is not in use. Everywhere else the system install prompt
 * is shown, either directly (app visible) or through a notification (app in background).
 */
class AppUpdater(
	private val context: Context,
	private val preferenceManager: PreferenceManager,
	private val notificationManager: NotificationManager
) {
	companion object {
		private const val TAG = "AppUpdater"
		private const val LATEST_RELEASE_URL =
			"https://api.github.com/repos/nizarcan/odea-mobile/releases/latest"
		private const val UPDATE_DIR = "updates"
		private const val PERIODIC_WORK_NAME = "app_update_periodic"
		private const val CHECK_INTERVAL_HOURS = 12L
		const val APK_ASSET_NAME = "Odea.apk"

		/** The F-Droid flavor gets its updates from F-Droid. */
		val isSupported: Boolean
			get() = !BuildConfig.FDROID

		/** Debug builds use a different application id, so they can never install a release APK. */
		val canSelfInstall: Boolean
			get() = isSupported && !BuildConfig.DEBUG
	}

	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
	private val json = Json { ignoreUnknownKeys = true }
	private val client by lazy {
		OkHttpClient.Builder()
			.connectTimeout(15, TimeUnit.SECONDS)
			.readTimeout(30, TimeUnit.SECONDS)
			.build()
	}
	private val downloadMutex = Mutex()
	private var launchCheckDone = false

	private val _prompt = MutableStateFlow<AppRelease?>(null)

	/** Release the in-app update sheet should show, or null when there is nothing to show. */
	val prompt: StateFlow<AppRelease?> = _prompt.asStateFlow()

	private val _installState = MutableStateFlow<UpdateInstallState>(UpdateInstallState.Idle)
	val installState: StateFlow<UpdateInstallState> = _installState.asStateFlow()

	private val updateDir: File
		get() = File(context.cacheDir, UPDATE_DIR)

	/** Checks once per process when the app UI first starts. */
	fun checkOnLaunch() {
		if (launchCheckDone || !isSupported) return
		launchCheckDone = true
		if (!preferenceManager.checkForUpdates && !preferenceManager.autoUpdate) return

		scope.launch {
			try {
				fetchNewerRelease()?.let { _prompt.value = it }
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				Logger.e(TAG, "couldn't check for updates", e)
			}
		}
	}

	/** Manual check. Returns true when an update was found, false when up to date, null on error. */
	suspend fun checkNow(): Boolean? {
		return try {
			val release = fetchNewerRelease()
			if (release != null) _prompt.value = release
			release != null
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			Logger.e(TAG, "couldn't check for updates", e)
			null
		}
	}

	fun dismissPrompt() {
		_prompt.value = null
		if (_installState.value is UpdateInstallState.Failed) {
			_installState.value = UpdateInstallState.Idle
		}
	}

	/** User initiated update from the sheet: download if needed, then show the system prompt. */
	fun downloadAndInstall(release: AppRelease) {
		val state = _installState.value
		if (state is UpdateInstallState.Downloading || state is UpdateInstallState.Installing) return

		scope.launch {
			try {
				val apk = download(release)
				install(apk, release, silent = false)
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				Logger.e(TAG, "update failed", e)
				_installState.value = UpdateInstallState.Failed(e.message)
			}
		}
	}

	/** Body of the periodic background job. */
	suspend fun runBackgroundUpdate() {
		if (!canSelfInstall || !preferenceManager.autoUpdate) return

		val release = fetchNewerRelease() ?: return
		val apk = download(release)

		when {
			// never yank the app away while it is on screen, offer it in the sheet instead
			isAppVisible() -> {
				_installState.value = UpdateInstallState.Idle
				_prompt.value = release
			}
			// installing kills the process, so do not interrupt a listening session
			canInstallSilently() && !isAudioActive() -> install(apk, release, silent = true)
			// the installer answers with a pending user action, which becomes a notification
			else -> install(apk, release, silent = false)
		}
	}

	fun scheduleBackgroundUpdates() {
		if (!isSupported) return
		val workManager = WorkManager.getInstance(context)

		if (canSelfInstall && preferenceManager.autoUpdate) {
			val request = PeriodicWorkRequestBuilder<AppUpdateWorker>(
				CHECK_INTERVAL_HOURS,
				TimeUnit.HOURS
			)
				.setConstraints(
					Constraints.Builder()
						.setRequiredNetworkType(NetworkType.CONNECTED)
						.setRequiresBatteryNotLow(true)
						.build()
				)
				.setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
				.build()
			workManager.enqueueUniquePeriodicWork(
				PERIODIC_WORK_NAME,
				ExistingPeriodicWorkPolicy.KEEP,
				request
			)
		} else {
			workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
		}
	}

	fun setAutoUpdate(enabled: Boolean) {
		preferenceManager.autoUpdate = enabled
		scheduleBackgroundUpdates()
	}

	/** Whether the system lets Odea install packages, which silent self updates require. */
	fun canRequestPackageInstalls(): Boolean =
		Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
			context.packageManager.canRequestPackageInstalls()

	private fun canInstallSilently(): Boolean =
		Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canRequestPackageInstalls()

	private suspend fun fetchNewerRelease(): AppRelease? = withContext(Dispatchers.IO) {
		val request = Request.Builder()
			.url(LATEST_RELEASE_URL)
			.header("Accept", "application/vnd.github+json")
			.build()

		val release = client.newCall(request).execute().use { response ->
			if (!response.isSuccessful) {
				throw IOException("GitHub responded with ${response.code}")
			}
			json.decodeFromString<AppRelease>(response.body.string())
		}

		release.takeIf {
			!it.draft &&
				!it.prerelease &&
				it.apk != null &&
				AppVersion.isNewer(it.tag, BuildConfig.VERSION_NAME)
		}
	}

	private suspend fun download(release: AppRelease): File = downloadMutex.withLock {
		withContext(Dispatchers.IO) {
			val asset = release.apk
				?: throw UpdateException("Release ${release.tag} has no $APK_ASSET_NAME")
			val expectedSha256 = asset.digest
				?.takeIf { it.startsWith("sha256:") }
				?.removePrefix("sha256:")
				?.lowercase()

			val dir = updateDir.apply { mkdirs() }
			val safeTag = release.tag.replace(Regex("[^A-Za-z0-9._-]"), "_")
			val target = File(dir, "Odea-$safeTag.apk")

			if (target.exists()) {
				val cachedIsValid = runCatching {
					if (expectedSha256 != null && sha256(target) != expectedSha256) {
						throw UpdateException("cached apk checksum mismatch")
					}
					verifyArchive(target)
				}.isSuccess
				if (cachedIsValid) return@withContext target
			}

			dir.listFiles()?.forEach { it.delete() }
			_installState.value = UpdateInstallState.Downloading(0f)

			val partial = File(dir, "${target.name}.part")
			val digest = MessageDigest.getInstance("SHA-256")
			val request = Request.Builder().url(asset.downloadUrl).build()

			try {
				client.newCall(request).execute().use { response ->
					if (!response.isSuccessful) {
						throw IOException("Download failed with ${response.code}")
					}
					val total = response.body.contentLength().takeIf { it > 0 } ?: asset.size
					response.body.byteStream().use { input ->
						partial.outputStream().use { output ->
							val buffer = ByteArray(64 * 1024)
							var written = 0L
							var lastPercent = -1
							while (true) {
								currentCoroutineContext().ensureActive()
								val read = input.read(buffer)
								if (read == -1) break
								output.write(buffer, 0, read)
								digest.update(buffer, 0, read)
								written += read
								if (total > 0) {
									val percent = (written * 100 / total).toInt().coerceAtMost(100)
									if (percent != lastPercent) {
										lastPercent = percent
										_installState.value =
											UpdateInstallState.Downloading(percent / 100f)
									}
								}
							}
						}
					}
				}

				val actualSha256 = digest.digest().toHex()
				if (expectedSha256 != null && actualSha256 != expectedSha256) {
					throw UpdateException("Downloaded update failed the checksum check")
				}
				if (!partial.renameTo(target)) {
					throw IOException("Couldn't move the downloaded update into place")
				}
				verifyArchive(target)
			} catch (e: Throwable) {
				partial.delete()
				target.delete()
				throw e
			}

			target
		}
	}

	@Suppress("DEPRECATION")
	private fun verifyArchive(apk: File) {
		val packageManager = context.packageManager
		val archive = packageManager.getPackageArchiveInfo(apk.path, 0)
			?: throw UpdateException("Downloaded update is not a valid APK")
		if (archive.packageName != context.packageName) {
			throw UpdateException("Downloaded update is for ${archive.packageName}")
		}
		val installed = packageManager.getPackageInfo(context.packageName, 0)
		if (PackageInfoCompat.getLongVersionCode(archive) <= PackageInfoCompat.getLongVersionCode(installed)) {
			throw UpdateException("Downloaded update is not newer than the installed version")
		}
	}

	private suspend fun install(apk: File, release: AppRelease, silent: Boolean) =
		withContext(Dispatchers.IO) {
			_installState.value = UpdateInstallState.Installing
			val installer = context.packageManager.packageInstaller

			// drop leftovers from earlier attempts, they would only hold on to disk space
			installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }

			val params = PackageInstaller.SessionParams(
				PackageInstaller.SessionParams.MODE_FULL_INSTALL
			).apply {
				setAppPackageName(context.packageName)
				setSize(apk.length())
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
					setInstallReason(PackageManager.INSTALL_REASON_USER)
				}
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
					setRequireUserAction(
						if (silent) {
							PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED
						} else {
							PackageInstaller.SessionParams.USER_ACTION_REQUIRED
						}
					)
				}
			}

			val sessionId = installer.createSession(params)
			try {
				installer.openSession(sessionId).use { session ->
					session.openWrite("base.apk", 0, apk.length()).use { output ->
						apk.inputStream().use { it.copyTo(output) }
						session.fsync(output)
					}
					session.commit(statusIntentSender(sessionId, release.tag))
				}
				Logger.i(TAG, "committed update to ${release.tag} (silent=$silent)")
			} catch (e: Exception) {
				runCatching { installer.abandonSession(sessionId) }
				throw e
			}
		}

	private fun statusIntentSender(sessionId: Int, version: String) =
		PendingIntent.getBroadcast(
			context,
			sessionId,
			Intent(context, AppUpdateReceiver::class.java)
				.setAction(AppUpdateReceiver.ACTION_INSTALL_STATUS)
				.putExtra(AppUpdateReceiver.EXTRA_VERSION, version),
			// the installer fills in the status extras, so this one has to stay mutable
			PendingIntent.FLAG_UPDATE_CURRENT or
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
		).intentSender

	// --- callbacks from AppUpdateReceiver ---

	internal fun onUserActionRequired(confirmIntent: Intent?, version: String?) {
		if (confirmIntent == null) {
			onInstallFailed(PackageInstaller.STATUS_FAILURE, "Installer returned no confirmation")
			return
		}
		confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

		if (isAppVisible()) {
			try {
				context.startActivity(confirmIntent)
				return
			} catch (e: Exception) {
				Logger.w(TAG, "couldn't open the install prompt directly", e)
			}
		}

		_installState.value = UpdateInstallState.Idle
		notificationManager.showUpdateReadyNotification(
			version = version,
			contentIntent = PendingIntent.getActivity(
				context,
				0,
				confirmIntent,
				PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
			)
		)
	}

	internal fun onInstallFailed(status: Int, message: String?) {
		if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
			Logger.i(TAG, "update was cancelled by the user")
			_installState.value = UpdateInstallState.Idle
			return
		}

		Logger.e(TAG, "update failed with status $status: $message")
		_installState.value = UpdateInstallState.Failed(message)
		if (!isAppVisible()) {
			notificationManager.showUpdateFailedNotification(message)
		}
	}

	/** Runs in the freshly installed process after any update of the app. */
	internal fun onPackageReplaced() {
		notificationManager.cancelNotification(NotificationIds.APP_UPDATE)
		val downloaded = updateDir.listFiles()?.any { it.extension == "apk" } == true
		updateDir.deleteRecursively()
		if (downloaded) {
			notificationManager.showUpdatedNotification(BuildConfig.VERSION_NAME)
		}
	}

	private fun isAppVisible(): Boolean =
		ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

	private fun isAudioActive(): Boolean =
		context.getSystemService<AudioManager>()?.isMusicActive == true

	private fun sha256(file: File): String {
		val digest = MessageDigest.getInstance("SHA-256")
		file.inputStream().use { input ->
			val buffer = ByteArray(64 * 1024)
			while (true) {
				val read = input.read(buffer)
				if (read == -1) break
				digest.update(buffer, 0, read)
			}
		}
		return digest.digest().toHex()
	}

	private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
