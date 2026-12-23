/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import io.github.nizarcan.odea.domain.model.DomainReplayGain
import io.github.nizarcan.odea.domain.model.settings.ReplayGainMode
import io.github.nizarcan.odea.playback.exoplayer.ExoStateHolder
import io.github.nizarcan.odea.playback.exoplayer.impl.playback.ExoAudioGainProcessor

@OptIn(UnstableApi::class)
class AudioGainManager(
	private val stateHolder: ExoStateHolder
) {

	fun applyGainMode(
		mode: ReplayGainMode
	) {
		onGainProcessors { it.applyGainMode(mode) }
	}

	fun resetGain() {
		onGainProcessors { it.resetGain() }
	}

	fun setAmplifierValues(withReplayGain: Float, withoutReplayGain: Float) {
		onGainProcessors {
			it.rgAmpValue = withReplayGain
			it.ampValue = withoutReplayGain
		}
	}

	fun setPreventClipping(value: Boolean) {
		onGainProcessors { it.preventClipping = value }
	}

	fun setReplayGainMetadata(metadata: DomainReplayGain?) {
		onGainProcessors { it.setReplayGainMetadata(metadata) }
	}

	private inline fun onGainProcessors(block: (ExoAudioGainProcessor) -> Unit) {
		block(stateHolder.gainProcessor)
		block(stateHolder.secondaryGainProcessor)
	}
}
