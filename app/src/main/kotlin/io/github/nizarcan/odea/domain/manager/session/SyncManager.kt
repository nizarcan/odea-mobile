/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.database.dao.SyncActionDao
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.database.entity.ProgressSyncContent
import io.github.nizarcan.odea.database.entity.SyncActionEntity
import io.github.nizarcan.odea.database.entity.SyncActionType
import io.github.nizarcan.odea.domain.repository.ProgressRepository
import io.github.nizarcan.odea.preferences.AccountPreferences
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.ui.core.SyncUiState
import io.github.nizarcan.odea.util.Logger
import io.github.nizarcan.odea.domain.work.LibrarySyncWorker
import io.github.nizarcan.odea.domain.work.SyncActionWorker
import io.github.nizarcan.odea.domain.work.WorkKeys
import io.github.nizarcan.odea.domain.work.WorkNames
import io.github.nizarcan.odea.domain.manager.session.signedInTransitions
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

data class SyncState(
	val isSyncing: Boolean = false,
	val progress: Float = 0f,
	@StringRes val message: Int = R.string.info_status_idle
)

class SyncManager(
	context: Context,
	private val syncDao: SyncActionDao,
	private val albumDao: AlbumDao,
	private val sessionManager: SessionManager,
	private val accountPreferences: AccountPreferences,
	private val preferenceManager: PreferenceManager,
	private val progressRepository: ProgressRepository,
	accountSession: AccountSession,
) : AutoCloseable {
	private val accountId = accountSession.accountId.orEmpty()
	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
	private val workManager = WorkManager.getInstance(context)

	private val lifecycleObserver = object : DefaultLifecycleObserver {
		override fun onStart(owner: LifecycleOwner) {
			scope.launch {
				runCatching {
					progressRepository.refreshFromServer(minIntervalMs = FOREGROUND_PROGRESS_COOLDOWN_MS)
				}
			}
		}
	}

	val syncState: StateFlow<SyncState> = combine(
		workManager.getWorkInfosForUniqueWorkFlow(WorkNames.LIBRARY_SYNC_MANUAL),
		workManager.getWorkInfosForUniqueWorkFlow(WorkNames.LIBRARY_SYNC_PERIODIC)
	) { manual, periodic ->
		val running = (manual + periodic)
			.firstOrNull { it.state == WorkInfo.State.RUNNING }

		if (running == null) {
			SyncState()
		} else {
			SyncState(
				isSyncing = true,
				progress = running.progress.getFloat(WorkKeys.PROGRESS, 0f),
				message = running.progress.getInt(
					WorkKeys.MESSAGE,
					R.string.info_status_idle
				)
			)
		}
	}.stateIn(
		scope = scope,
		started = SharingStarted.WhileSubscribed(5000),
		initialValue = SyncState()
	)

	val syncUiState: StateFlow<SyncUiState> = syncState
		.map { state ->
			if (state.isSyncing) {
				SyncUiState.Syncing(state.progress, state.message)
			} else {
				SyncUiState.Idle
			}
		}
		.stateIn(
			scope = scope,
			started = SharingStarted.WhileSubscribed(5000),
			initialValue = SyncUiState.Idle
		)

	init {
		// keep the continue-listening shelf fresh when the app comes back to the foreground
		ProcessLifecycleOwner.get().lifecycle.addObserver(lifecycleObserver)

		scope.launch {
			sessionManager.sessionState
				.signedInTransitions()
				.collect {
					startPeriodicSync()
					schedulePendingActions()
				}
		}
	}

	override fun close() {
		runCatching {
			ProcessLifecycleOwner.get().lifecycle.removeObserver(lifecycleObserver)
		}
		scope.cancel()
	}

	fun startPeriodicSync(syncImmediately: Boolean = true) {
		if (sessionManager.sessionState.value !is SessionState.Authenticated) return

		schedulePeriodicWork()

		if (!syncImmediately) return

		scope.launch {
			if (albumDao.getAlbumCount() == 0 || accountPreferences.lastFullSyncTime <= 0L) {
				Logger.i("SyncManager", "Syncing now because we haven't synced before")
				enqueueManualSync(
					force = false,
					policy = ExistingWorkPolicy.KEEP
				)
			}
		}
	}

	private fun schedulePeriodicWork() {
		Logger.i("SyncManager", "Scheduling periodic sync.")

		val request =
			PeriodicWorkRequestBuilder<LibrarySyncWorker>(6, TimeUnit.HOURS)
				// do not pull the whole library right after an account switch: new accounts are
				// synced explicitly because their database is empty, existing ones on the next tick
				.setInitialDelay(1, TimeUnit.HOURS)
				.setConstraints(networkConstraints())
				.setInputData(
					workDataOf(
						WorkKeys.FORCE to false,
						WorkKeys.PERIODIC to true
					)
				)
				.setBackoffCriteria(
					BackoffPolicy.EXPONENTIAL,
					30,
					TimeUnit.SECONDS
				)
				.addTag(WorkNames.SYNC_TAG)
				.build()

		workManager.enqueueUniquePeriodicWork(
			WorkNames.LIBRARY_SYNC_PERIODIC,
			ExistingPeriodicWorkPolicy.UPDATE,
			request
		)
	}

	fun triggerManualSync() {
		if (sessionManager.sessionState.value !is SessionState.Authenticated) return

		schedulePeriodicWork()
		accountPreferences.lastFullSyncTime = 0
		enqueueManualSync(force = true)
	}

	private fun enqueueManualSync(
		force: Boolean,
		policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE
	) {
		val request = OneTimeWorkRequestBuilder<LibrarySyncWorker>()
			.setConstraints(networkConstraints())
			.setInputData(
				workDataOf(
					WorkKeys.ACCOUNT_ID to accountId,
					WorkKeys.FORCE to force
				)
			)
			.setBackoffCriteria(
				BackoffPolicy.EXPONENTIAL,
				30,
				TimeUnit.SECONDS
			)
			.addTag(WorkNames.SYNC_TAG)
			.build()

		workManager.enqueueUniqueWork(
			WorkNames.LIBRARY_SYNC_MANUAL,
			policy,
			request
		)
	}

	fun stopPeriodicSync() {
		workManager.cancelUniqueWork(WorkNames.LIBRARY_SYNC_PERIODIC)
		workManager.cancelUniqueWork(WorkNames.LIBRARY_SYNC_MANUAL)
		workManager.cancelUniqueWork(WorkNames.SYNC_ACTIONS)
	}

	suspend fun stopPeriodicSyncAndWait() {
		workManager.cancelUniqueWork(WorkNames.LIBRARY_SYNC_PERIODIC).await()
		workManager.cancelUniqueWork(WorkNames.LIBRARY_SYNC_MANUAL).await()
		workManager.cancelUniqueWork(WorkNames.SYNC_ACTIONS).await()
	}

	fun enqueueAction(
		actionType: SyncActionType,
		itemId: String,
		time: Instant = Clock.System.now(),
		content: String? = null
	) {
		scope.launch {
			syncDao.enqueue(
				action = SyncActionEntity(
					actionType = actionType,
					itemId = itemId,
					content = content,
					time = time
				)
			)
			scheduleActionWorker()
		}
	}

	/**
	 * Queues a book progress update, replacing any previously queued update for the same album:
	 * only the latest position matters.
	 */
	fun enqueueProgress(
		albumId: String,
		currentTime: Duration,
		duration: Duration,
		isFinished: Boolean,
		updatedAtMs: Long = Clock.System.now().toEpochMilliseconds()
	) {
		scope.launch {
			val content = Json.encodeToString(
				ProgressSyncContent(
					albumId = albumId,
					currentTimeMs = currentTime.inWholeMilliseconds,
					durationMs = duration.inWholeMilliseconds,
					isFinished = isFinished,
					updatedAtMs = updatedAtMs
				)
			)

			syncDao.removeProgressActions(albumId)
			syncDao.enqueue(
				action = SyncActionEntity(
					actionType = SyncActionType.PROGRESS,
					itemId = albumId,
					content = content
				)
			)
			scheduleActionWorker()
		}
	}

	/**
	 * Drops a stale queued progress update after a newer position was synced directly.
	 */
	fun clearQueuedProgress(albumId: String) {
		scope.launch {
			syncDao.removeProgressActions(albumId)
		}
	}

	private fun schedulePendingActions() {
		scope.launch {
			if (syncDao.getPendingActions().isNotEmpty()) {
				scheduleActionWorker()
			}
		}
	}

	private fun scheduleActionWorker() {
		val request = OneTimeWorkRequestBuilder<SyncActionWorker>()
			.setInputData(workDataOf(WorkKeys.ACCOUNT_ID to accountId))
			.setConstraints(networkConstraints())
			.setBackoffCriteria(
				BackoffPolicy.EXPONENTIAL,
				30,
				TimeUnit.SECONDS
			)
			.addTag(WorkNames.SYNC_ACTION_TAG)
			.build()

		workManager.enqueueUniqueWork(
			WorkNames.SYNC_ACTIONS,
			ExistingWorkPolicy.APPEND_OR_REPLACE,
			request
		)
	}

	private fun networkConstraints() = Constraints.Builder()
		.setRequiredNetworkType(NetworkType.CONNECTED)
		.build()

	private companion object {
		const val FOREGROUND_PROGRESS_COOLDOWN_MS = 60_000L
	}
}
