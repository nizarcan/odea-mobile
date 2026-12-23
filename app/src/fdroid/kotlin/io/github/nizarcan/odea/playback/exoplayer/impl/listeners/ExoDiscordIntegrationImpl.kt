package io.github.nizarcan.odea.playback.exoplayer.impl.listeners

import android.content.Context
import androidx.media3.common.Player
import io.github.nizarcan.odea.discord.CoverArtUploadManager
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.repository.AlbumRepository
import io.github.nizarcan.odea.domain.repository.SongRepository

@Suppress("UNUSED_PARAMETER")
class ExoDiscordIntegrationImpl(
	val player: Player,
	context: Context,
	preferenceManager: PreferenceManager,
	songRepository: SongRepository,
	albumRepository: AlbumRepository,
	coverArtUploadManager: CoverArtUploadManager
) : ExoDiscordIntegration
