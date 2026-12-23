/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import io.github.nizarcan.odea.domain.parser.LogLineParser

class LogManager {
	fun clearLogs() {
		Runtime.getRuntime().exec(arrayOf("logcat", "-c"))
	}

	fun logFlow() = flow {
		val process = Runtime.getRuntime().exec(arrayOf("logcat", "--format=tag"))
		val completionHandle = currentCoroutineContext().job.invokeOnCompletion {
			process.destroy()
		}
		try {
			process.inputStream.bufferedReader().use { reader ->
				var id = 0
				while (currentCoroutineContext().isActive) {
					val nextLine = reader.readLine() ?: break
					val parsedLine = LogLineParser.parseString(nextLine, id++)
					emit(parsedLine)
				}
			}
		} finally {
			completionHandle.dispose()
			process.destroy()
		}
	}.flowOn(Dispatchers.IO)
}
