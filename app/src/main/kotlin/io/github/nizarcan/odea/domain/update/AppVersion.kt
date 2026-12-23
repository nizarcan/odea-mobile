/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.update

/** Compares release tags such as `v0.2.0` numerically, segment by segment. */
object AppVersion {
	/** Returns the numeric segments of [version], or null when it is not a plain dotted version. */
	fun parse(version: String): List<Int>? {
		val core = version.trim()
			.removePrefix("v")
			.removePrefix("V")
			.substringBefore('-')
			.substringBefore('+')
		if (core.isEmpty()) return null
		return core.split('.').map { it.toIntOrNull() ?: return null }
	}

	/** True when [remote] is strictly newer than [local]. Unparseable versions are never newer. */
	fun isNewer(remote: String, local: String): Boolean {
		val remoteParts = parse(remote) ?: return false
		val localParts = parse(local) ?: return false
		for (i in 0 until maxOf(remoteParts.size, localParts.size)) {
			val r = remoteParts.getOrElse(i) { 0 }
			val l = localParts.getOrElse(i) { 0 }
			if (r != l) return r > l
		}
		return false
	}
}
