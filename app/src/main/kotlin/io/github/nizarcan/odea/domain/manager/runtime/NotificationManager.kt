/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.runtime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.PendingIntent
import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE
import io.github.nizarcan.odea.BuildConfig
import io.github.nizarcan.odea.R
import android.app.NotificationManager as AndroidNotificationManager

object NotificationIds {
	const val MEDIA_SESSION = 1000
	const val DOWNLOAD_LIBRARY = 1001
	const val SYNC_LIBRARY = 1002
	const val DOWNLOAD_MIGRATION = 1003
	const val APP_UPDATE = 1004
}

object NotificationStringIds {
	const val CHANNEL_GROUP_MEDIA_PLAYBACK = "media_playback_group"
	const val CHANNEL_GROUP_BACKGROUND_ACTIVITIES = "background_activities_group"
	const val CHANNEL_MEDIA_SESSION_ID = "media_session"
	const val CHANNEL_SYNC_ID = "library_sync"
	const val CHANNEL_DOWNLOAD_ID = "music_downloads"
	const val CHANNEL_APP_UPDATE_ID = "app_updates"
}

class NotificationManager(
	private val context: Context
) {
	private val notificationManager =
		context.getSystemService(Context.NOTIFICATION_SERVICE) as AndroidNotificationManager

	init {
		createNotificationChannels()
	}

	private fun createNotificationChannels() {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			val mediaPlaybackGroup = NotificationChannelGroup(
				NotificationStringIds.CHANNEL_GROUP_MEDIA_PLAYBACK,
				"Playback"
			)

			val backgroundActivitiesGroup = NotificationChannelGroup(
				NotificationStringIds.CHANNEL_GROUP_BACKGROUND_ACTIVITIES,
				"Background activities"
			)

			val mediaSessionChannel = NotificationChannel(
				NotificationStringIds.CHANNEL_MEDIA_SESSION_ID,
				"Media controls",
				AndroidNotificationManager.IMPORTANCE_LOW
			).apply {
				description = "Dedicated notification for media playback control"
				setSound(
					null, AudioAttributes.Builder()
						.setUsage(AudioAttributes.USAGE_MEDIA)
						.setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
						.build()
				)
				enableLights(false)
				enableVibration(false)
				group = NotificationStringIds.CHANNEL_GROUP_MEDIA_PLAYBACK
			}

			val syncChannel = NotificationChannel(
				NotificationStringIds.CHANNEL_SYNC_ID,
				"Library synchronization",
				AndroidNotificationManager.IMPORTANCE_LOW
			).apply {
				description = "Notifications for database synchronization updates"
				group = NotificationStringIds.CHANNEL_GROUP_BACKGROUND_ACTIVITIES
			}

			val downloadChannel = NotificationChannel(
				NotificationStringIds.CHANNEL_DOWNLOAD_ID,
				"Music downloads",
				AndroidNotificationManager.IMPORTANCE_LOW
			).apply {
				description = "Notifications for music file and media downloads"
				group = NotificationStringIds.CHANNEL_GROUP_BACKGROUND_ACTIVITIES
			}

			val appUpdateChannel = NotificationChannel(
				NotificationStringIds.CHANNEL_APP_UPDATE_ID,
				"App updates",
				AndroidNotificationManager.IMPORTANCE_DEFAULT
			).apply {
				description = "Notifications about new Odea versions"
				group = NotificationStringIds.CHANNEL_GROUP_BACKGROUND_ACTIVITIES
			}

			deleteOrphanNotificationChannels()

			notificationManager.apply {
				createNotificationChannelGroups(
					listOf(
						mediaPlaybackGroup,
						backgroundActivitiesGroup
					)
				)

				createNotificationChannels(
					listOfNotNull(
						mediaSessionChannel,
						syncChannel,
						downloadChannel,
						appUpdateChannel.takeIf { !BuildConfig.FDROID }
					)
				)
			}
		}
	}

	fun deleteOrphanNotificationChannels() {
		val currentChannels = listOfNotNull(
			NotificationStringIds.CHANNEL_SYNC_ID,
			NotificationStringIds.CHANNEL_MEDIA_SESSION_ID,
			NotificationStringIds.CHANNEL_DOWNLOAD_ID,
			NotificationStringIds.CHANNEL_APP_UPDATE_ID.takeIf { !BuildConfig.FDROID }
		)

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			notificationManager.notificationChannels.forEach { channel ->
				val channelId = channel.id

				if (channelId in currentChannels) {
					return@forEach
				}

				notificationManager.deleteNotificationChannel(channelId)
			}
		}
	}

	fun createProgressNotification(
		id: Int,
		title: String,
		message: String,
		progress: Float,
		indeterminate: Boolean
	): Notification {
		val channelId =
			if (id == NotificationIds.SYNC_LIBRARY) {
				NotificationStringIds.CHANNEL_SYNC_ID
			} else {
				NotificationStringIds.CHANNEL_DOWNLOAD_ID
			}
		return NotificationCompat.Builder(context, channelId)
			.setForegroundServiceBehavior(FOREGROUND_SERVICE_IMMEDIATE)
			.setSmallIcon(R.drawable.ic_odea)
			.setContentTitle(title)
			.setContentText(message)
			.setPriority(NotificationCompat.PRIORITY_LOW)
			.setCategory(NotificationCompat.CATEGORY_PROGRESS)
			.setOngoing(true)
			.setOnlyAlertOnce(true)
			.setProgress(100, (progress * 100).toInt(), indeterminate)
			.build()
	}

	/** The update is downloaded and the system needs the user to confirm the install. */
	fun showUpdateReadyNotification(version: String?, contentIntent: PendingIntent) {
		showAppUpdateNotification(
			title = context.getString(R.string.notice_update_ready),
			message = context.getString(R.string.info_update_ready, version ?: ""),
			contentIntent = contentIntent
		)
	}

	fun showUpdateFailedNotification(reason: String?) {
		showAppUpdateNotification(
			title = context.getString(R.string.notice_update_failed),
			message = reason ?: context.getString(R.string.info_update_failed),
			contentIntent = launchAppIntent()
		)
	}

	fun showUpdatedNotification(version: String) {
		showAppUpdateNotification(
			title = context.getString(R.string.notice_app_updated),
			message = context.getString(R.string.info_app_updated, version),
			contentIntent = launchAppIntent()
		)
	}

	private fun showAppUpdateNotification(
		title: String,
		message: String,
		contentIntent: PendingIntent?
	) {
		val notification = NotificationCompat.Builder(
			context,
			NotificationStringIds.CHANNEL_APP_UPDATE_ID
		)
			.setSmallIcon(R.drawable.ic_odea)
			.setContentTitle(title)
			.setContentText(message)
			.setStyle(NotificationCompat.BigTextStyle().bigText(message))
			.setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
			.setContentIntent(contentIntent)
			.setAutoCancel(true)
			.build()
		// silently dropped by the system when notifications are not allowed
		notificationManager.notify(NotificationIds.APP_UPDATE, notification)
	}

	private fun launchAppIntent(): PendingIntent? {
		val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
			?: return null
		return PendingIntent.getActivity(
			context,
			0,
			intent,
			PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
		)
	}

	fun cancelNotification(id: Int) {
		notificationManager.cancel(id)
	}
}
