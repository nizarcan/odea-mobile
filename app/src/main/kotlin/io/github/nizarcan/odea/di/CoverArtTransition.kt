/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.di

import coil3.decode.DataSource
import coil3.request.SuccessResult
import coil3.transition.CrossfadeTransition
import coil3.transition.Transition
import coil3.transition.TransitionTarget

/**
 * Covers that are already in memory should draw immediately. Disk hits only get a short fade,
 * while network loads keep the caller's duration.
 */
class OdeaTransitionFactory(
	private val durationMillis: Int
) : Transition.Factory {
	override fun create(target: TransitionTarget, result: coil3.request.ImageResult): Transition {
		if (durationMillis <= 0 || result !is SuccessResult) {
			return Transition.Factory.NONE.create(target, result)
		}

		val duration = when (result.dataSource) {
			DataSource.NETWORK -> durationMillis
			DataSource.DISK -> minOf(durationMillis, MAX_DISK_FADE_MS)
			else -> return Transition.Factory.NONE.create(target, result)
		}

		return CrossfadeTransition(target, result, duration)
	}

	private companion object {
		const val MAX_DISK_FADE_MS = 120
	}
}
