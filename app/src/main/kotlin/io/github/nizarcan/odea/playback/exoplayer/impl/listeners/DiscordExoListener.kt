package io.github.nizarcan.odea.playback.exoplayer.impl.listeners

import androidx.media3.common.Player

interface ExoDiscordIntegration : Player.Listener {
	fun release() {}

	companion object {
		const val DISCORD_APPLICATION_ID = "1554936646405984446"
	}
}
