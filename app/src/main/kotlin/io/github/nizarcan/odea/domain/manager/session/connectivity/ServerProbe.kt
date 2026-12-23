/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.session.connectivity

import android.os.SystemClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds

/**
 * Remembers whether the server just answered, so signing in and the connectivity checks around it
 * do not each send their own ping.
 */
class ServerProbe(private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime) {
	private class Attempt(val startedAt: Long) {
		val result = CompletableDeferred<Result<Unit>>()

		@Volatile
		var answeredAt = 0L
	}

	@Volatile
	private var latest: Attempt? = null

	/** Runs a [request] whose outcome tells whether the server is reachable. */
	suspend fun <T> record(request: suspend () -> T): T {
		val attempt = Attempt(elapsedRealtime()).also { latest = it }
		val result = try {
			Result.success(request())
		} catch (e: Throwable) {
			Result.failure(e)
		}
		attempt.answeredAt = elapsedRealtime()
		attempt.result.complete(result.map { })
		return result.getOrThrow()
	}

	/**
	 * Waits for the request that is already running or takes the answer of one that just succeeded,
	 * unless it started before [networkChangedAt]. Sends a [ping] otherwise. It runs in [scope], so
	 * the next check can pick it up when this one is cancelled.
	 */
	suspend fun check(
		scope: CoroutineScope,
		networkChangedAt: Long?,
		ping: suspend () -> Unit
	): Result<Unit> {
		val attempt = latest?.takeIf { networkChangedAt == null || it.startedAt > networkChangedAt }
		if (attempt != null) {
			val wasRunning = !attempt.result.isCompleted
			val result = attempt.result.await()
			val isUsable = if (result.isSuccess) {
				elapsedRealtime() - attempt.answeredAt <= FRESH_MS
			} else {
				wasRunning && result.exceptionOrNull() !is CancellationException
			}
			if (isUsable) return result
		}
		return scope.async(start = CoroutineStart.UNDISPATCHED) {
			try {
				Result.success(record(ping))
			} catch (e: Exception) {
				Result.failure(e)
			}
		}.await()
	}

	fun reset() {
		latest = null
	}

	private companion object {
		val FRESH_MS = 5.seconds.inWholeMilliseconds
	}
}
