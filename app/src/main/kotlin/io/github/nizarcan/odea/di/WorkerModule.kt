/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.di

import org.koin.androidx.workmanager.dsl.workerOf
import org.koin.dsl.module
import io.github.nizarcan.odea.domain.work.AppUpdateWorker
import io.github.nizarcan.odea.domain.work.DownloadMigrationWorker
import io.github.nizarcan.odea.domain.work.DownloadWorker
import io.github.nizarcan.odea.domain.work.LibrarySyncWorker
import io.github.nizarcan.odea.domain.work.SyncActionWorker

val workerModule = module {
	workerOf(::DownloadWorker)
	workerOf(::DownloadMigrationWorker)
	workerOf(::LibrarySyncWorker)
	workerOf(::SyncActionWorker)
	workerOf(::AppUpdateWorker)
}
