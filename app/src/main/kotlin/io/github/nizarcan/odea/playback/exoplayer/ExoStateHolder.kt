/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.os.Bundle
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.flac.FlacExtractor
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ogg.OggExtractor
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.ts.AdtsExtractor
import androidx.media3.extractor.wav.WavExtractor
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.manager.playback.EqualizerManager
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.domain.manager.session.DownloadManager
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.model.ListeningDeviceInfo
import io.github.nizarcan.odea.domain.repository.ProgressRepository
import io.github.nizarcan.odea.domain.manager.session.SyncManager
import io.github.nizarcan.odea.domain.manager.session.connectivity.ConnectivityManager
import io.github.nizarcan.odea.domain.manager.session.connectivity.ReachabilityFlow
import io.github.nizarcan.odea.domain.repository.PlayerStateRepository
import io.github.nizarcan.odea.playback.exoplayer.impl.AudiobookChapterControls
import io.github.nizarcan.odea.playback.exoplayer.impl.AudiobookForwardingPlayer
import io.github.nizarcan.odea.playback.exoplayer.impl.BetterShuffleOrder
import io.github.nizarcan.odea.playback.exoplayer.impl.cache.OdeaDataSource
import io.github.nizarcan.odea.playback.exoplayer.impl.listeners.ExoDiscordIntegration
import io.github.nizarcan.odea.playback.exoplayer.impl.listeners.ExoDiscordIntegrationImpl
import io.github.nizarcan.odea.playback.exoplayer.impl.listeners.AudiobookProgressExoListener
import io.github.nizarcan.odea.playback.exoplayer.impl.listeners.ScrobbleExoListener
import io.github.nizarcan.odea.playback.exoplayer.impl.playback.ExoAudioGainProcessor
import io.github.nizarcan.odea.playback.exoplayer.impl.playback.ExoEqualizerManager
import io.github.nizarcan.odea.playback.exoplayer.impl.source.TranscodeMediaSourceFactory
import io.github.nizarcan.odea.BuildConfig
import io.github.nizarcan.odea.domain.model.DomainChapter
import io.github.nizarcan.odea.discord.CoverArtUploadManager
import io.github.nizarcan.odea.domain.repository.AlbumRepository
import io.github.nizarcan.odea.domain.repository.AudiobookChapterRepository
import io.github.nizarcan.odea.domain.repository.SongRepository
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.database.entity.SyncActionType
import io.github.nizarcan.odea.util.Logger
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

@OptIn(UnstableApi::class)
class ExoStateHolder(
	private val context: Context,
	private val preferenceManager: PreferenceManager,
	private val dataSource: OdeaDataSource.OdeaDataSourceFactory,
	private val stateRepository: PlayerStateRepository,
	private val equalizerManager: EqualizerManager,
	private val reachability: ReachabilityFlow,
	private val syncManager: SyncManager,
	private val sessionManager: SessionManager,
	private val connectivityManager: ConnectivityManager,
	private val downloadManager: DownloadManager,
	private val audiobookChapterRepository: AudiobookChapterRepository,
	private val progressRepository: ProgressRepository,
	private val songRepository: SongRepository,
	private val albumRepository: AlbumRepository,
	private val coverArtUploadManager: CoverArtUploadManager,
	private val albumDao: AlbumDao,
	accountSession: AccountSession
) : AutoCloseable {
	private val mutex = Mutex()
	private val listenerScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
	private var equalizerJob: Job? = null
	private var exoEqualizerManager: ExoEqualizerManager? = null
	private var scrobbleListener: ScrobbleExoListener? = null
	private var progressListener: AudiobookProgressExoListener? = null
	private var chapterControls: AudiobookChapterControls? = null
	private var discordIntegration: ExoDiscordIntegration? = null
	private var statePersister: PlaybackStatePersister? = null

	private data class OriginalMediaMetadata(
		val title: CharSequence?,
		val subtitle: CharSequence?
	)

	private val originalMediaMetadata = mutableMapOf<String, OriginalMediaMetadata>()

	private var isInitialized = false

	init {
		accountSession.track(this)
	}

	// ExoPlaybackService and AudioGainManager depends on these fields below
	lateinit var player: ExoPlayer

	/** What the media session exposes: chapter aware for books, the plain player otherwise. */
	lateinit var sessionPlayer: Player
		private set

	/**
	 * The playback service owns one long lived media session (Android Auto stays bound to it across
	 * account switches) and attaches the active account's player to it. Set by the service while
	 * this holder is the attached one.
	 */
	@Volatile
	var attachedSession: MediaLibraryService.MediaLibrarySession? = null

	/** Called on the main thread after [initState] built a new player. */
	var onPlayerCreated: ((ExoStateHolder) -> Unit)? = null

	/** Called on the main thread right before the player is released, so it can be detached. */
	var onPlayerReleasing: ((ExoStateHolder) -> Unit)? = null

	val isPlayerReady: Boolean
		get() = isInitialized

	val gainProcessor = ExoAudioGainProcessor()

	val secondaryGainProcessor = ExoAudioGainProcessor()

	private val crossfadeDurationUs: Long
		get() = (preferenceManager.crossfadeDuration * C.MICROS_PER_SECOND).toLong()

	// touching the player directly throws an IllegalStateException (one can't access another thread's)
	@Volatile
	private var shuffleEnabled = false

	private val crossfadePlanProvider = object : ExoPlayer.CrossfadePlanProvider {
		override fun getCrossfadeOverlapUs(fromMediaItem: MediaItem, toMediaItem: MediaItem): Long {
			if (shuffleEnabled) return C.TIME_UNSET
			val fromAlbum = fromMediaItem.mediaMetadata.extras?.getString(ALBUM_ID_EXTRA)
			val toAlbum = toMediaItem.mediaMetadata.extras?.getString(ALBUM_ID_EXTRA)
			return if (fromAlbum != null && fromAlbum == toAlbum) 0 else C.TIME_UNSET
		}
	}

	private val extractorsFactory = ExtractorsFactory {
		arrayOf(
			FlacExtractor(),
			WavExtractor(),
			FragmentedMp4Extractor(DefaultSubtitleParserFactory.UNSUPPORTED),
			Mp4Extractor(DefaultSubtitleParserFactory.UNSUPPORTED),
			OggExtractor(),
			MatroskaExtractor(DefaultSubtitleParserFactory.UNSUPPORTED),
			AdtsExtractor(AdtsExtractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING),
			Mp3Extractor(Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING)
		)
	}

	private fun createAudioSink(
		context: Context,
		audioProcessors: Array<AudioProcessor>
	): AudioSink {
		val audioSinkBuilder = DefaultAudioSink.Builder(context)

		if (preferenceManager.floatOutputEnabled) {
			// using setAudioProcessors will indirectly use the default audio processor chain
			// which by default uses the silence skipper and playback speed audio processors,
			// they both don't work with anything that isn't 16 bit pcm,
			// so exoplayer (our fork) will just happily ignore the replaygain processor
			// that's why this below is being done
			audioSinkBuilder
				.setEnableFloatOutput(true)
				.setAudioProcessorChain(object : AudioProcessorChain {
					override fun getAudioProcessors(inputFormat: Format): Array<out AudioProcessor> {
						return audioProcessors
					}

					override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
						return PlaybackParameters.DEFAULT
					}

					override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean {
						return false
					}

					override fun getMediaDuration(playoutDuration: Long): Long {
						return playoutDuration
					}

					override fun getSkippedOutputFrameCount(): Long {
						return 0
					}
				})
		} else {
			audioSinkBuilder.setAudioProcessors(audioProcessors)
		}

		return audioSinkBuilder.build()
	}

	private fun createRenderers(context: Context): RenderersFactory {
		val audioSink = createAudioSink(context, arrayOf(gainProcessor))
		val secondaryAudioSink = crossfadeDurationUs.takeIf { it > 0 }?.let {
			createAudioSink(context, arrayOf(secondaryGainProcessor))
		}

		return object : RenderersFactory {
			override fun createRenderers(
				eventHandler: Handler,
				videoRendererEventListener: VideoRendererEventListener,
				audioRendererEventListener: AudioRendererEventListener,
				textRendererOutput: TextOutput,
				metadataRendererOutput: MetadataOutput
			): Array<Renderer> {
				return arrayOf(
					FfmpegAudioRenderer(
						eventHandler,
						audioRendererEventListener,
						audioSink
					),
					MediaCodecAudioRenderer(
						context,
						MediaCodecSelector.DEFAULT,
						eventHandler,
						audioRendererEventListener,
						audioSink
					)
				)
			}

			override fun createSecondaryRenderer(
				renderer: Renderer,
				eventHandler: Handler,
				videoRendererEventListener: VideoRendererEventListener,
				audioRendererEventListener: AudioRendererEventListener,
				textRendererOutput: TextOutput,
				metadataRendererOutput: MetadataOutput
			): Renderer? {
				val sink = secondaryAudioSink ?: return null
				return when (renderer) {
					is FfmpegAudioRenderer -> FfmpegAudioRenderer(
						eventHandler,
						audioRendererEventListener,
						sink
					)

					is MediaCodecAudioRenderer -> MediaCodecAudioRenderer(
						context,
						MediaCodecSelector.DEFAULT,
						eventHandler,
						audioRendererEventListener,
						sink
					)

					else -> null
				}
			}
		}
	}

	private fun makeButtons(player: Player) = buildList {
		// books replace shuffle/repeat with book level skip buttons; the standard previous/next
		// slots stay untouched (they are chapter aware through the forwarding player)
		if (sessionManager.progress != null) {
			add(
				CommandButton.Builder(CommandButton.ICON_SKIP_BACK)
					.setDisplayName(
						context.getString(R.string.action_skip_back, preferenceManager.skipBackSeconds)
					)
					.setSlots(CommandButton.SLOT_BACK_SECONDARY)
					.setSessionCommand(SessionCommand(COMMAND_SKIP_BACK, Bundle.EMPTY))
					.build()
			)

			add(
				CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD)
					.setDisplayName(
						context.getString(
							R.string.action_skip_forward,
							preferenceManager.skipForwardSeconds
						)
					)
					.setSlots(CommandButton.SLOT_FORWARD_SECONDARY)
					.setSessionCommand(SessionCommand(COMMAND_SKIP_FORWARD, Bundle.EMPTY))
					.build()
			)

			return@buildList
		}

		add(
			CommandButton.Builder(
				if (player.shuffleModeEnabled) {
					CommandButton.ICON_SHUFFLE_ON
				} else {
					CommandButton.ICON_SHUFFLE_OFF
				}
			)
				.setDisplayName(context.getString(R.string.action_shuffle))
				.setSessionCommand(SessionCommand(COMMAND_SHUFFLE, Bundle.EMPTY))
				.build()
		)

		add(
			CommandButton.Builder(
				when (player.repeatMode) {
					Player.REPEAT_MODE_OFF -> CommandButton.ICON_REPEAT_OFF
					Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL
					else -> CommandButton.ICON_REPEAT_ONE
				}
			)
				.setDisplayName(context.getString(R.string.action_repeat))
				.setSessionCommand(SessionCommand(COMMAND_REPEAT, Bundle.EMPTY))
				.build()
		)
	}

	private val loadControl: LoadControl = DefaultLoadControl.Builder().apply {
		setBufferDurationsMs(
			/* minBufferMs = */ 32_000,
			/* maxBufferMs = */ 64_000,
			/* bufferForPlaybackMs = */ 2_500,
			/* bufferForPlaybackAfterRebufferMs = */ 5_000
		)
		setBackBuffer(10_000, true)
	}.build()

	@Synchronized
	private fun createPlayerInstance(): ExoPlayer {
		val mediaSourceFactory =
			TranscodeMediaSourceFactory(
				delegate = DefaultMediaSourceFactory(dataSource, extractorsFactory),
				dataSourceFactory = dataSource,
				extractorsFactory = extractorsFactory,
				preferenceManager = preferenceManager,
				connectivityManager = connectivityManager,
				downloadManager = downloadManager,
				sessionManager = sessionManager
			)

		player = ExoPlayer.Builder(
			context,
			createRenderers(context)
		).apply {
			setLoadControl(loadControl)
			setMediaSourceFactory(mediaSourceFactory)
			setHandleAudioBecomingNoisy(true)
			setWakeMode(C.WAKE_MODE_NETWORK)
			if (crossfadeDurationUs > 0) {
				setCrossfadeConfiguration(
					ExoPlayer.CrossfadeConfiguration(crossfadeDurationUs, crossfadePlanProvider)
				)
			}
		}.build()
			.apply {
				setAudioAttributes(
					AudioAttributes.Builder()
						.setUsage(C.USAGE_MEDIA)
						.setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
						.build(),
					true
				)

				trackSelectionParameters =
					trackSelectionParameters.buildUpon().setAudioOffloadPreferences(
						TrackSelectionParameters.AudioOffloadPreferences
							.Builder()
							.setIsGaplessSupportRequired(preferenceManager.gaplessPlayback)
							.setAudioOffloadMode(
								if (preferenceManager.audioOffload) {
									TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
								} else {
									TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
								}
							)
							.build()
					).build()
			}
			.also { player ->
				player.preloadConfiguration = ExoPlayer.PreloadConfiguration(
					10.seconds.toLong(DurationUnit.MICROSECONDS)
				)

				player.addListener(object : Player.Listener {
					override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
						shuffleEnabled = shuffleModeEnabled
						attachedSession?.setCustomLayout(makeButtons(player))
					}

					override fun onRepeatModeChanged(repeatMode: Int) {
						attachedSession?.setCustomLayout(makeButtons(player))
					}

					// only real listening counts, not a queue restored in the paused state
					override fun onIsPlayingChanged(isPlaying: Boolean) {
						if (isPlaying) markAlbumPlayed(player.currentMediaItem)
					}

					override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
						if (player.isPlaying) markAlbumPlayed(mediaItem)
					}
				})

				player.addListener(
					ExoDiscordIntegrationImpl(
						player = player,
						context = context,
						preferenceManager = preferenceManager,
						songRepository = songRepository,
						albumRepository = albumRepository,
						coverArtUploadManager = coverArtUploadManager
					).also { discordIntegration = it }
				)

				attachPlayerListeners(player)
			}

		return player
	}

	/**
	 * Shows the current chapter in the media notification / Android Auto by replacing the media
	 * item title (the card reads the session metadata, not the notification text). Only metadata
	 * changes, so the player updates the media source in place without touching playback.
	 *
	 * The original title/subtitle of the item are remembered the first time a chapter is shown, so
	 * later chapter changes keep using the book title as the subtitle and leaving the book restores
	 * the untouched metadata.
	 */
	private fun updateChapterMetadata(chapter: DomainChapter?) {
		val index = player.currentMediaItemIndex
		if (index == C.INDEX_UNSET) return

		val mediaItem = player.currentMediaItem ?: return
		val metadata = mediaItem.mediaMetadata
		val mediaId = mediaItem.mediaId

		val original = if (chapter != null) {
			originalMediaMetadata.getOrPut(mediaId) {
				OriginalMediaMetadata(metadata.title, metadata.subtitle)
			}
		} else {
			originalMediaMetadata.remove(mediaId)
				?: OriginalMediaMetadata(metadata.title, metadata.subtitle)
		}

		val bookTitle = metadata.albumTitle
		val title = chapter?.title ?: original.title ?: return
		val subtitle = if (chapter != null) {
			bookTitle ?: original.subtitle
		} else {
			original.subtitle
		}

		if (metadata.title?.toString() == title.toString() &&
			metadata.subtitle?.toString() == subtitle?.toString()
		) {
			return
		}

		player.replaceMediaItem(
			index,
			mediaItem.buildUpon()
				.setMediaMetadata(
					metadata.buildUpon()
						.setTitle(title)
						.setSubtitle(subtitle)
						.build()
				)
				.build()
		)
	}

	private fun attachPlayerListeners(player: ExoPlayer) {
		scrobbleListener = ScrobbleExoListener(
			player = player,
			isReachable = reachability.isReachable,
			sessionManager = sessionManager,
			preferenceManager = preferenceManager,
			queueScrobble = { songId, time ->
				syncManager.enqueueAction(SyncActionType.SCROBBLE, songId, time)
			}
		)

		chapterControls = AudiobookChapterControls(
			player = player,
			chapterRepository = audiobookChapterRepository,
			isBookProvider = { sessionManager.progress != null }
		)

		progressListener = AudiobookProgressExoListener(
			player = player,
			chapterRepository = audiobookChapterRepository,
			progressRepository = progressRepository,
			sessionManager = sessionManager,
			syncManager = syncManager,
			reachability = reachability,
			deviceInfo = buildListeningDeviceInfo(),
			onChapterChanged = ::updateChapterMetadata
		)

		exoEqualizerManager = ExoEqualizerManager(equalizerManager, context).apply {
			player.addListener(this)
			applyEqualizerMode(equalizerManager.config.value.mode)
			equalizerJob = listenerScope.launch {
				equalizerManager.config.collect { updateConfig() }
			}
		}
	}

	private fun buildListeningDeviceInfo(): ListeningDeviceInfo {
		val androidId = runCatching {
			Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
		}.getOrNull()

		return ListeningDeviceInfo(
			clientName = "Odea",
			clientVersion = BuildConfig.VERSION_NAME,
			deviceId = androidId?.takeIf { it.isNotBlank() } ?: Build.FINGERPRINT,
			manufacturer = Build.MANUFACTURER,
			model = Build.MODEL
		)
	}

	private fun createSessionPlayer(exoPlayer: ExoPlayer): Player = AudiobookForwardingPlayer(
		delegate = exoPlayer,
		controls = requireNotNull(chapterControls) {
			"chapter controls must exist before the session player"
		},
		// fixed per account: every account owns its own holder and player
		isBook = sessionManager.progress != null
	)

	/**
	 * Music servers don't all report play history, so remember the album locally for the Recent
	 * shelves (phone and Android Auto). Book accounts mirror server progress instead.
	 */
	private fun markAlbumPlayed(mediaItem: MediaItem?) {
		if (sessionManager.progress != null) return
		val albumId = mediaItem?.mediaMetadata?.extras?.getString(ALBUM_ID_EXTRA) ?: return
		listenerScope.launch(Dispatchers.IO) {
			runCatching { albumDao.setAlbumLastPlayedAt(albumId, Clock.System.now()) }
				.onFailure { Logger.w(TAG, "Could not mark album $albumId as played", it) }
		}
	}

	/** Buttons for the media session's custom layout (notification, Android Auto). */
	fun customLayout(): List<CommandButton> = makeButtons(player)

	/** Handles the custom session commands sent to the attached session. */
	fun handleCustomCommand(
		session: MediaSession,
		action: String,
		args: Bundle
	): SessionResult {
		if (!isInitialized) return SessionResult(SessionError.ERROR_INVALID_STATE)

		when (action) {
			COMMAND_SHUFFLE -> {
				val enabled = args.getBoolean(SHUFFLE_ENABLED_KEY, !player.shuffleModeEnabled)

				args.getIntArray(SHUFFLE_ORDER_KEY)
					?.takeIf { it.size == player.mediaItemCount }
					?.let { player.shuffleOrder = BetterShuffleOrder(it) }

				player.shuffleModeEnabled = enabled

				session.broadcastCustomCommand(
					SessionCommand(COMMAND_SHUFFLE_STATE, Bundle.EMPTY),
					Bundle().apply {
						putBoolean(SHUFFLE_ENABLED_KEY, enabled)
						putIntArray(SHUFFLE_ORDER_KEY, player.shuffleOrder.toIntArray())
					}
				)
			}

			COMMAND_REPEAT -> {
				player.repeatMode = when (player.repeatMode) {
					Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
					Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
					else -> Player.REPEAT_MODE_OFF
				}
			}

			COMMAND_SKIP_BACK ->
				chapterControls?.skipBackward(preferenceManager.skipBackSeconds.seconds)

			COMMAND_SKIP_FORWARD ->
				chapterControls?.skipForward(preferenceManager.skipForwardSeconds.seconds)

			else -> return SessionResult(SessionError.ERROR_NOT_SUPPORTED)
		}

		return SessionResult(SessionResult.RESULT_SUCCESS)
	}

	private fun androidx.media3.exoplayer.source.ShuffleOrder.toIntArray(): IntArray {
		val order = IntArray(length)
		var index = firstIndex
		for (position in order.indices) {
			order[position] = index
			index = getNextIndex(index)
		}
		return order
	}

	/**
	 * Called by the playback service: builds the player once, no matter how many controllers bind
	 * (and after a switch has replaced the previous holder).
	 */
	fun ensureInitialized(): ExoStateHolder {
		if (!isInitialized) initState()
		return this
	}

	fun initState() {
		if (isInitialized) return

		createPlayerInstance()
		sessionPlayer = createSessionPlayer(player)

		// auto builds the queue before any order is pushed, so seed ours to keep the chosen song first
		player.shuffleOrder = BetterShuffleOrder(
			player.mediaItemCount,
			player.currentMediaItemIndex
		)

		// Own the playback state in the service stack so Android Auto sessions persist without UI.
		statePersister = PlaybackStatePersister(
			player = player,
			stateRepository = stateRepository,
			songRepository = songRepository,
			scope = listenerScope
		).also { it.start() }

		isInitialized = true
		onPlayerCreated?.invoke(this@ExoStateHolder)
	}

	suspend fun flushAudiobookProgress() {
		progressListener?.flushForSwitch()
	}

	/** Flushes the persisted queue/position, e.g. before an account switch or service stop. */
	suspend fun flushPlaybackState() {
		statePersister?.flush()
	}

	/** Blocking flush for Android lifecycle callbacks. */
	fun flushPlaybackStateBlocking() {
		statePersister?.flushBlocking()
	}

	/** Releases the player (the service owned media session stays alive). */
	@Synchronized
	fun releasePlayer() {
		if (!isInitialized) return

		// capture the final position while the player is still alive
		statePersister?.let { persister ->
			runCatching { persister.flushBlocking() }
				.onFailure { Logger.w(TAG, "Could not flush playback state before release", it) }
			persister.close()
		}
		statePersister = null

		// let the service move its session off this player before it is released
		runCatching { onPlayerReleasing?.invoke(this) }
			.onFailure { Logger.e(TAG, "Could not detach the player from the session", it) }
		attachedSession = null

		equalizerJob?.cancel()
		equalizerJob = null
		exoEqualizerManager?.release()
		exoEqualizerManager = null
		scrobbleListener?.release()
		scrobbleListener = null
		progressListener?.release()
		progressListener = null
		chapterControls?.release()
		chapterControls = null
		originalMediaMetadata.clear()
		discordIntegration?.release()
		discordIntegration = null

		player.stop()
		player.release()
		isInitialized = false
	}

	override fun close() {
		runCatching { releasePlayer() }
		runCatching { listenerScope.cancel() }
	}

	fun restartPlayback() {
		if (!isInitialized) return
		releasePlayer()
		initState()
	}

	fun reloadNetworkDataSource() {
		if (!isInitialized) return

		val player = player
		val mediaItemIndex = player.currentMediaItemIndex
		val mediaItem = player.currentMediaItem ?: return
		if (mediaItemIndex == C.INDEX_UNSET) return

		val position = player.currentPosition.coerceAtLeast(0L)
		val playWhenReady = player.playWhenReady
		player.replaceMediaItem(mediaItemIndex, mediaItem)
		player.seekTo(mediaItemIndex, position)
		player.playWhenReady = playWhenReady
	}

	companion object {
		private const val TAG = "ExoStateHolder"

		const val COMMAND_SHUFFLE = "COMMAND_SHUFFLE"
		const val COMMAND_SHUFFLE_STATE = "COMMAND_SHUFFLE_STATE"
		const val SHUFFLE_ORDER_KEY = "shuffle_order"
		const val SHUFFLE_ENABLED_KEY = "shuffle_enabled"
		const val COMMAND_REPEAT = "COMMAND_REPEAT"
		const val COMMAND_SKIP_BACK = "COMMAND_SKIP_BACK"
		const val COMMAND_SKIP_FORWARD = "COMMAND_SKIP_FORWARD"


		fun newSessionToken(context: Context): SessionToken {
			return SessionToken(context, ComponentName(context, ExoPlaybackService::class.java))
		}
	}
}
