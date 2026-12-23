/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer.impl

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

/**
 * Player exposed to the media session.
 *
 * Next/previous (both the plain and the media item variants) are routed through the audiobook
 * chapter logic for chaptered books and fall through to the wrapped player for everything else,
 * so music keeps Media3's default behaviour (including its 3 second seek-to-previous threshold).
 *
 * Media3 only advertises seek-to-next when the queue has another media item. A single file book
 * has no next item, but it does have a next chapter, so books advertise next/previous themselves.
 * Available commands are otherwise delegated unchanged.
 *
 * For a book, next/previous are a no-op when there is no chapter to go to: a book without chapters
 * never jumps to another file, and the last chapter's "next" does nothing. Restarting the first
 * chapter on "previous" is the regular chapter behaviour.
 */
@OptIn(UnstableApi::class)
class AudiobookForwardingPlayer(
	private val delegate: Player,
	private val controls: AudiobookChapterControls,
	private val isBook: Boolean
) : ForwardingPlayer(delegate) {
	override fun getAvailableCommands(): Player.Commands {
		val commands = super.getAvailableCommands()
		if (!isBook) return commands

		return commands.buildUpon()
			.add(Player.COMMAND_SEEK_TO_NEXT)
			.add(Player.COMMAND_SEEK_TO_PREVIOUS)
			.build()
	}

	override fun seekToNext() {
		if (controls.handleNext()) return
		if (controls.isLiveBook()) return
		super.seekToNext()
	}

	override fun seekToPrevious() {
		if (controls.handlePrevious()) return
		if (controls.isLiveBook()) return
		super.seekToPrevious()
	}

	override fun seekToNextMediaItem() {
		if (controls.handleNext()) return
		if (controls.isLiveBook()) return
		super.seekToNextMediaItem()
	}

	override fun seekToPreviousMediaItem() {
		if (controls.handlePrevious()) return
		if (controls.isLiveBook()) return
		super.seekToPreviousMediaItem()
	}
}
