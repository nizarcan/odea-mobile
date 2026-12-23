/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Runs [sync] at most once at a time and shares its result with everyone who asks for it meanwhile.
 *
 * The sync runs in [scope] instead of the first caller's scope, so a caller that goes away does not
 * take it down for the others. It is only cancelled once nobody waits for it anymore.
 */
class SharedSync(
	private val scope: CoroutineScope,
	private val sync: suspend (onProgress: suspend (Float, Int) -> Unit) -> Result<Unit>
) {
	private class Run {
		val progress = MutableStateFlow<Pair<Float, Int>?>(null)
		lateinit var result: Deferred<Result<Unit>>
		var callers = 0
	}

	private val lock = Any()
	private var current: Run? = null

	suspend fun joinOrStart(
		onProgress: suspend (Float, Int) -> Unit = { _, _ -> }
	): Result<Unit> {
		val run = synchronized(lock) { (current ?: start()).also { it.callers++ } }
		return await(run, onProgress)
	}

	/** Returns `null` right away when nothing is running. */
	suspend fun joinRunning(): Result<Unit>? {
		val run = synchronized(lock) { current?.also { it.callers++ } } ?: return null
		return await(run)
	}

	private fun start(): Run {
		val run = Run()
		current = run
		run.result = scope.async {
			sync { progress, message -> run.progress.value = progress to message }
		}
		run.result.invokeOnCompletion { clear(run) }
		return run
	}

	private fun clear(run: Run) = synchronized(lock) {
		if (current === run) current = null
	}

	private suspend fun await(
		run: Run,
		onProgress: suspend (Float, Int) -> Unit = { _, _ -> }
	): Result<Unit> = try {
		coroutineScope {
			val reporter = launch {
				run.progress.filterNotNull().collect { (progress, message) ->
					onProgress(progress, message)
				}
			}
			run.result.await().also { reporter.cancel() }
		}
	} catch (e: CancellationException) {
		currentCoroutineContext().ensureActive()
		// the shared run was cancelled (its account was closed), not this caller
		Result.failure(e)
	} finally {
		leave(run)
	}

	private fun leave(run: Run) = synchronized(lock) {
		if (--run.callers == 0 && run.result.isActive) {
			clear(run)
			run.result.cancel()
		}
	}
}
