/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer.impl

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import io.github.nizarcan.odea.domain.playback.mapBookPositionToTrack
import io.github.nizarcan.odea.domain.playback.mapTrackPositionToBook
import io.github.nizarcan.odea.domain.playback.nextChapterIndex
import io.github.nizarcan.odea.domain.playback.previousChapterIndex
import io.github.nizarcan.odea.domain.playback.usesChapterNavigation
import io.github.nizarcan.odea.domain.repository.AudiobookBook
import io.github.nizarcan.odea.domain.repository.AudiobookChapterRepository
import io.github.nizarcan.odea.playback.exoplayer.ALBUM_ID_EXTRA
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Chapter aware next/previous and book level skip for audiobooks.
 *
 * [isBook] is true when the active server supports book progress (Audiobookshelf), independent of
 * whether the book has chapters: chapter navigation is only used when chapters exist, everything
 * else keeps the player's regular track navigation. Skip back/forward is always book level for
 * books, so it crosses file boundaries even for books without chapters.
 *
 * Must be called from the player's application thread.
 */
class AudiobookChapterControls(
	private val player: Player,
	private val chapterRepository: AudiobookChapterRepository,
	private val isBookProvider: () -> Boolean
) : Player.Listener {
	private val isBook: Boolean
		get() = isBookProvider()

	private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

	@Volatile
	private var book: AudiobookBook? = null

	@Volatile
	private var requestedAlbumId: String? = null

	init {
		player.addListener(this)
		refresh()
	}

	override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
		refresh()
	}

	private fun refresh() {
		val albumId = player.currentMediaItem
			?.mediaMetadata
			?.extras
			?.getString(ALBUM_ID_EXTRA)
			?.takeIf { it.isNotBlank() }

		requestedAlbumId = albumId

		if (albumId == null) {
			book = null
			return
		}
		if (book?.albumId == albumId) return

		scope.launch {
			val loaded = chapterRepository.book(albumId)
			// the player must only be accessed on its application thread, so compare against the
			// album requested on the main thread instead
			if (requestedAlbumId == albumId) {
				book = loaded
			}
		}
	}

	private fun bookPosition(book: AudiobookBook): Duration? {
		val currentItem = player.currentMediaItem ?: return null
		val index = book.tracks.indexOfFirst { it.songId == currentItem.mediaId }
		if (index < 0) return null

		return mapTrackPositionToBook(
			trackDurations = book.tracks.map { it.duration },
			trackIndex = index,
			offsetInTrack = player.currentPosition.coerceAtLeast(0L).milliseconds
		)
	}

	private fun seekTo(book: AudiobookBook, position: Duration) {
		val clamped = position.coerceIn(Duration.ZERO, book.duration)
		val target = mapBookPositionToTrack(
			trackDurations = book.tracks.map { it.duration },
			position = clamped
		) ?: return

		val songId = book.tracks.getOrNull(target.trackIndex)?.songId ?: return
		val itemIndex = (0 until player.mediaItemCount).firstOrNull { index ->
			player.getMediaItemAt(index).mediaId == songId
		} ?: return

		player.seekTo(itemIndex, target.offsetInTrack.inWholeMilliseconds)
	}

	private fun chapterBook(): AudiobookBook? =
		book?.takeIf { usesChapterNavigation(isBook, it.chapters) }

	/**
	 * Whether the active server is an audiobook server right now. Unlike the value captured when
	 * the media session was built, this follows account changes.
	 */
	fun isLiveBook(): Boolean = isBook

	/**
	 * Jumps to the next chapter. Returns false when the current item is not a chaptered book, in
	 * which case the caller should use the regular next navigation.
	 */
	fun handleNext(): Boolean {
		val currentBook = chapterBook() ?: return false
		val position = bookPosition(currentBook) ?: return false
		val index = nextChapterIndex(currentBook.chapters, position)
		if (index < 0) return false

		seekTo(currentBook, currentBook.chapters[index].start)
		return true
	}

	/**
	 * Restarts the current chapter unless within 3 seconds of its start, then goes to the previous
	 * one. Returns false when the current item is not a chaptered book.
	 */
	fun handlePrevious(): Boolean {
		val currentBook = chapterBook() ?: return false
		val position = bookPosition(currentBook) ?: return false
		val index = previousChapterIndex(currentBook.chapters, position)
		if (index < 0) return false

		seekTo(currentBook, currentBook.chapters[index].start)
		return true
	}

	fun skipBackward(delta: Duration) {
		val currentBook = book
		if (isBook && currentBook != null) {
			val position = bookPosition(currentBook)
			if (position != null) {
				seekTo(currentBook, position - delta)
				return
			}
		}

		player.seekTo((player.currentPosition - delta.inWholeMilliseconds).coerceAtLeast(0L))
	}

	fun skipForward(delta: Duration) {
		val currentBook = book
		if (isBook && currentBook != null) {
			val position = bookPosition(currentBook)
			if (position != null) {
				seekTo(currentBook, position + delta)
				return
			}
		}

		val duration = player.duration
		val target = player.currentPosition + delta.inWholeMilliseconds
		player.seekTo(if (duration > 0) target.coerceAtMost(duration) else target)
	}

	fun release() {
		player.removeListener(this)
		scope.cancel()
		book = null
	}
}
