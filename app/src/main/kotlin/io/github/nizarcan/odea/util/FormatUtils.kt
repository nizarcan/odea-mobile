/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.util

import com.appmattus.crypto.Algorithm
import kotlin.math.log10
import kotlin.math.pow
import kotlin.time.Duration

private val FILE_SIZE_UNITS = arrayOf("B", "KB", "MB", "GB", "TB", "PB")
private val HEX_CHARS = charArrayOf(
	'0', '1', '2', '3', '4', '5', '6', '7',
	'8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
)

private fun StringBuilder.appendTwoDigits(value: Long) {
	if (value in 0..9) append('0')
	append(value)
}

/**
 * Formats a `Duration` as a `String` in HH:MM:SS
 * format. If there is no hours, the 00: at the
 * beginning will be omitted
 */
fun Duration.toHoursMinutesSeconds(): String {
	val totalSeconds = inWholeSeconds
	val hours = totalSeconds / 3600
	val minutes = (totalSeconds % 3600) / 60
	val seconds = totalSeconds % 60

	return buildString(8) {
		if (hours > 0) {
			appendTwoDigits(hours)
			append(':')
		}
		appendTwoDigits(minutes)
		append(':')
		appendTwoDigits(seconds)
	}
}

/**
 * Formats a `Duration` as a summary string, ex. 12h 30m
 */
fun Duration.toSummaryString(): String {
	val hours = inWholeHours
	val minutes = inWholeMinutes % 60
	return if (hours > 0) {
		"${hours}h ${minutes}m"
	} else {
		"${minutes}m"
	}
}

/**
 * Formats a `Long` as a human-readable file size
 * string, e.g. 1 GB
 */
fun Long.toFileSize(): String {
	if (this <= 0) return "0 B"
	val digitGroups = (log10(this.toDouble()) / log10(1000.0)).toInt()
		.coerceIn(0, FILE_SIZE_UNITS.lastIndex)

	val size = this / 1000.0.pow(digitGroups.toDouble())
	val roundedSize = (size * 100).toInt() / 100.0

	return "$roundedSize ${FILE_SIZE_UNITS[digitGroups]}"
}

/**
 * Hash `String` using a non-cryptographic and non-expensive algorithm (xxHash), returns a formatted hex string.
 */
fun String.xxHash32(): String {
	val bytes = Algorithm.XXHash32().createDigest().digest(this.toByteArray(Charsets.UTF_8))
	val chars = CharArray(bytes.size * 2)
	for (i in bytes.indices) {
		val v = bytes[i].toInt() and 0xFF
		chars[i * 2] = HEX_CHARS[v ushr 4]
		chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
	}
	return String(chars)
}
