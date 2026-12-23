/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.screen.queue.viewmodel

import androidx.lifecycle.ViewModel
import io.github.nizarcan.odea.domain.manager.session.connectivity.ReachabilityFlow
import io.github.nizarcan.odea.domain.manager.session.DownloadManager

class QueueViewModel(
	reachability: ReachabilityFlow,
	downloadManager: DownloadManager
) : ViewModel() {
	val isReachable = reachability.isReachable
	val downloadedSongs = downloadManager.downloadedSongs
}
