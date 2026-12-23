/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.di

internal data class SizedCoverArtUrl(
	val url: String,
	val cacheKey: String
)

internal val COVER_ART_BUCKETS = intArrayOf(50, 100, 200, 512, 1024, 4096)

/**
 * The smallest cached version of a cover that is larger than [targetPx]. Scaling it down is free,
 * unlike another download of the same picture.
 */
internal fun largerCachedCoverArt(
	baseUrl: String,
	targetPx: Int,
	coverArtId: String?,
	isCached: (cacheKey: String) -> Boolean
): SizedCoverArtUrl? = COVER_ART_BUCKETS.asSequence()
	.filter { it > targetPx }
	.map { sizedCoverArtUrl(baseUrl, it.toString(), serverSizedUrl = null, coverArtId) }
	.firstOrNull { isCached(it.cacheKey) }

/**
 * Computes the network URL and the image cache key for a cover displayed at
 * [subsonicTargetSize] (a bucket from `SizeInterceptor`).
 *
 * When the server resized the URL itself ([serverSizedUrl] is not null) the URL already points at
 * one of the server's fixed size buckets, so no `size` parameter is added and the cache key only
 * depends on that URL (stable per cover id and bucket). Otherwise the previous Subsonic/Jellyfin
 * behaviour is kept exactly: `size` is appended and the key is derived from the cover id when the
 * URL has one.
 */
internal fun sizedCoverArtUrl(
	baseUrl: String,
	subsonicTargetSize: String,
	serverSizedUrl: String?,
	coverArtId: String?
): SizedCoverArtUrl {
	if (serverSizedUrl != null) {
		return SizedCoverArtUrl(
			url = serverSizedUrl,
			cacheKey = "$serverSizedUrl#server-size"
		)
	}

	val separator = if (baseUrl.contains('?')) "&" else "?"
	val url = "$baseUrl${separator}size=$subsonicTargetSize"
	val keyBase = coverArtId ?: baseUrl

	return SizedCoverArtUrl(
		url = url,
		cacheKey = "$keyBase#size=$subsonicTargetSize"
	)
}
