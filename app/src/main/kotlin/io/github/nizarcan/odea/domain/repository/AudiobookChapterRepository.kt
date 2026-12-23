/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.repository

import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.domain.model.DomainChapter
import io.github.nizarcan.odea.domain.playback.AudiobookTrack
import io.github.nizarcan.odea.domain.playback.TrackPosition
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

data class AudiobookBook(
	val albumId: String,
	val tracks: List<AudiobookTrack>,
	val chapters: List<DomainChapter>
) {
	val trackStartMs: LongArray = LongArray(tracks.size).also { starts ->
		var offset = 0L
		for (i in tracks.indices) {
			starts[i] = offset
			offset += tracks[i].duration.inWholeMilliseconds.coerceAtLeast(0L)
		}
	}

	val duration: Duration = tracks.fold(Duration.ZERO) { acc, track -> acc + track.duration }

	private val trackIndexBySongId: Map<String, Int> = buildMap(tracks.size) {
		tracks.forEachIndexed { index, track -> put(track.songId, index) }
	}

	fun trackIndexOf(songId: String): Int = trackIndexBySongId[songId] ?: -1

	fun bookPositionFor(songId: String, offsetInTrack: Duration): Duration? {
		val index = trackIndexBySongId[songId] ?: return null
		val trackLength = tracks[index].duration.inWholeMilliseconds.coerceAtLeast(0L)
		val clampedOffset = offsetInTrack.inWholeMilliseconds.coerceIn(0L, trackLength)
		return (trackStartMs[index] + clampedOffset).milliseconds
	}

	fun trackPositionFor(position: Duration): TrackPosition? {
		if (tracks.isEmpty()) return null
		val total = duration.inWholeMilliseconds.coerceAtLeast(0L)
		if (total <= 0L) return TrackPosition(0, Duration.ZERO)

		val target = position.inWholeMilliseconds.coerceIn(0L, total)
		var low = 0
		var high = tracks.lastIndex
		var index = 0
		while (low <= high) {
			val mid = (low + high) ushr 1
			if (trackStartMs[mid] <= target) {
				index = mid
				low = mid + 1
			} else {
				high = mid - 1
			}
		}
		// If target sits exactly on a track boundary past a 0-length or preceding track, advance to the matching track
		while (index < tracks.lastIndex && target >= trackStartMs[index + 1]) {
			index++
		}
		val length = tracks[index].duration.inWholeMilliseconds.coerceAtLeast(0L)
		val offset = (target - trackStartMs[index]).coerceIn(0L, length)
		return TrackPosition(index, offset.milliseconds)
	}
}

/**
 * Loads the track list and chapters of audiobooks from the local database (so they work offline and
 * for downloaded books) and keeps a small cache for the albums played recently.
 */
class AudiobookChapterRepository(
	private val albumDao: AlbumDao
) {
	private val cache = object : LinkedHashMap<String, AudiobookBook>(CACHE_SIZE, 0.75f, true) {
		override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AudiobookBook>) =
			size > CACHE_SIZE
	}

	fun cached(albumId: String): AudiobookBook? = synchronized(cache) { cache[albumId] }

	suspend fun book(albumId: String): AudiobookBook? {
		cached(albumId)?.let { return it }

		val album = albumDao.getAlbumById(albumId) ?: return null
		val book = AudiobookBook(
			albumId = albumId,
			tracks = album.songs
				.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }))
				.map { AudiobookTrack(songId = it.songId, duration = it.duration) },
			chapters = album.album.chapters.orEmpty()
		)

		synchronized(cache) { cache[albumId] = book }
		return book
	}

	private companion object {
		const val CACHE_SIZE = 4
	}
}
