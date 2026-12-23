/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import io.github.nizarcan.odea.domain.model.DomainExplicitStatus
import io.github.nizarcan.odea.domain.repository.PlayerStateRepository
import io.github.nizarcan.odea.domain.repository.SongRepository
import io.github.nizarcan.odea.ui.core.PlayerUiState
import io.github.nizarcan.odea.ui.core.QueueSong
import io.github.nizarcan.odea.ui.core.toDomainSong
import io.github.nizarcan.odea.ui.core.toQueueSong
import io.github.nizarcan.odea.util.Logger
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

/**
 * Persists the player's current queue, selection, modes and position independently of the phone UI.
 *
 * This lives in the account's playback holder so Android Auto cold starts (where no Activity or
 * [io.github.nizarcan.odea.playback.PlayerRepository] exists) still save what was played. Writes are coalesced
 * and serialized; progress is saved while playing as well as on every structural change, seek,
 * transition, pause and flush.
 */
@OptIn(UnstableApi::class)
internal class PlaybackStatePersister(
	private val player: ExoPlayer,
	private val stateRepository: PlayerStateRepository,
	private val songRepository: SongRepository,
	private val scope: CoroutineScope
) : Player.Listener, AutoCloseable {
	private companion object {
		const val TAG = "PlaybackStatePersister"
		const val TICK_INTERVAL_MS = 3_000L
		const val STRUCTURE_DEBOUNCE_MS = 100L
		const val FLUSH_TIMEOUT_MS = 2_000L
	}

	private data class Snapshot(
		val generation: Long,
		val items: List<MediaItem>,
		val currentIndex: Int,
		val positionMs: Long,
		val durationMs: Long,
		val isPaused: Boolean,
		val shuffleEnabled: Boolean,
		val shuffleOrder: List<Int>,
		val repeatMode: Int,
		val playbackSpeed: Float,
		val pitch: Float
	)

	private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
	private val writeMutex = Mutex()

	@Volatile
	private var baseline: PlayerUiState = PlayerUiState()

	@Volatile
	private var baselineLoaded = false

	@Volatile
	private var hasStateToPersist = false

	@Volatile
	private var closed = false

	@Volatile
	private var applyingBaseline = false

	private var pendingSaveAfterBaseline = false
	private var baselineJob: Job? = null
	private var scheduledJob: Job? = null
	private var tickerJob: Job? = null
	private var generation = 0L
	private var lastWrittenGeneration = 0L

	// Guarded by writeMutex. Seeded from the last saved state so radio/placeholder entries keep
	// their metadata, and only queried from the database when an id is not cached yet.
	private val queueCache = HashMap<String, QueueSong>()
	private val songCache = HashMap<String, io.github.nizarcan.odea.domain.model.DomainSong>()

	fun start() {
		runCatching { player.addListener(this) }
			.onFailure { Logger.w(TAG, "Could not observe the player", it) }

		if (player.mediaItemCount > 0) {
			hasStateToPersist = true
			pendingSaveAfterBaseline = true
		}

		baselineJob = scope.launch(Dispatchers.IO) {
			val saved = runCatching { stateRepository.getState() }
				.onFailure { Logger.w(TAG, "Could not read saved playback state", it) }
				.getOrDefault(PlayerUiState())

			writeMutex.withLock {
				baseline = saved
				saved.queue.forEach { queueCache.putIfAbsent(it.id, it) }
				saved.currentSong?.let { songCache.putIfAbsent(it.id, it) }
			}

			withContext(Dispatchers.Main.immediate) {
				if (closed) return@withContext

				// Restore the persisted modes once, without treating our own restore as a change.
				applyingBaseline = true
				try {
					if (player.shuffleModeEnabled != saved.isShuffleEnabled) {
						player.shuffleModeEnabled = saved.isShuffleEnabled
					}
					if (player.repeatMode != saved.repeatMode) {
						player.repeatMode = saved.repeatMode
					}
				} finally {
					applyingBaseline = false
				}

				baselineLoaded = true
				if (hasStateToPersist && pendingSaveAfterBaseline) {
					pendingSaveAfterBaseline = false
					requestSave(0L)
				}
				if (player.isPlaying) startTicker()
			}
		}
	}

	private fun startTicker() {
		tickerJob?.cancel()
		tickerJob = scope.launch {
			while (isActive && !closed) {
				delay(TICK_INTERVAL_MS)
				if (closed) break
				if (player.isPlaying) {
					requestSave(0L)
				} else {
					break
				}
			}
		}
	}

	private fun onPlayerEvent(delayMs: Long) {
		if (closed || applyingBaseline) return
		hasStateToPersist = true
		if (!baselineLoaded) {
			pendingSaveAfterBaseline = true
			return
		}
		requestSave(delayMs)
	}

	private fun requestSave(delayMs: Long) {
		if (closed) return
		if (!baselineLoaded) {
			pendingSaveAfterBaseline = true
			return
		}

		scheduledJob?.cancel()
		scheduledJob = null

		if (delayMs > 0L) {
			scheduledJob = scope.launch {
				delay(delayMs)
				if (!closed && baselineLoaded) {
					scheduledJob = null
					persist(captureSnapshot())
				}
			}
		} else {
			persist(captureSnapshot())
		}
	}

	private fun persist(snapshot: Snapshot) {
		ioScope.launch {
			runCatching { writeSnapshot(snapshot) }
				.onFailure { Logger.w(TAG, "Could not persist playback state", it) }
		}
	}

	private fun captureSnapshot(): Snapshot {
		val count = player.mediaItemCount
		val items = if (count > 0) (0 until count).map(player::getMediaItemAt) else emptyList()
		val index = player.currentMediaItemIndex.takeIf { it in items.indices } ?: C.INDEX_UNSET
		val positionMs = if (index != C.INDEX_UNSET) {
			player.currentPosition.coerceAtLeast(0L)
		} else {
			0L
		}
		val durationMs = if (index != C.INDEX_UNSET) {
			player.duration.takeIf { it > 0L }
				?: items.getOrNull(index)?.mediaMetadata?.durationMs?.takeIf { it > 0L }
				?: 0L
		} else {
			0L
		}
		val shuffleOrder = if (player.shuffleModeEnabled && count > 0) {
			runCatching { player.shuffleOrder.toOrder() }.getOrDefault(emptyList())
		} else {
			emptyList()
		}
		val parameters = player.playbackParameters
		val isPaused = !player.playWhenReady ||
			player.playbackState == Player.STATE_ENDED ||
			player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE

		return Snapshot(
			generation = ++generation,
			items = items,
			currentIndex = index,
			positionMs = positionMs,
			durationMs = durationMs,
			isPaused = isPaused,
			shuffleEnabled = player.shuffleModeEnabled,
			shuffleOrder = shuffleOrder,
			repeatMode = player.repeatMode,
			playbackSpeed = parameters.speed,
			pitch = parameters.pitch
		)
	}

	private suspend fun writeSnapshot(snapshot: Snapshot) {
		withContext(Dispatchers.IO) {
			writeMutex.withLock {
				if (snapshot.generation < lastWrittenGeneration) return@withLock
				val state = buildState(snapshot)
				if (snapshot.generation < lastWrittenGeneration) return@withLock
				stateRepository.setState(state)
				lastWrittenGeneration = snapshot.generation
			}
		}
	}

	private suspend fun buildState(snapshot: Snapshot): PlayerUiState {
		val queue = resolveQueue(snapshot.items)
		val validIndex = snapshot.currentIndex.takeIf { it in queue.indices } ?: C.INDEX_UNSET
		val currentId = snapshot.items.getOrNull(validIndex)?.mediaId
		val currentSong = if (currentId != null) {
			songCache[currentId] ?: queue.getOrNull(validIndex)?.toDomainSong()
		} else {
			null
		}

		val durationMs = snapshot.durationMs.takeIf { it > 0L }
			?: queue.getOrNull(validIndex)?.duration?.inWholeMilliseconds
			?: 0L
		val progress = if (validIndex != C.INDEX_UNSET && durationMs > 0L) {
			(snapshot.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
		} else {
			0f
		}

		val count = snapshot.items.size
		val shuffleOrder = snapshot.shuffleOrder.takeIf { order ->
			snapshot.shuffleEnabled &&
				order.size == count &&
				order.toSet().size == count &&
				order.all { it in 0 until count }
		}.orEmpty()

		val preservePitch = if (abs(snapshot.playbackSpeed - 1f) < 0.001f) {
			baseline.preservePitch
		} else {
			abs(snapshot.pitch - snapshot.playbackSpeed) > 0.001f
		}

		return PlayerUiState(
			queue = queue,
			currentSong = currentSong,
			currentIndex = validIndex,
			isPaused = snapshot.isPaused,
			isShuffleEnabled = snapshot.shuffleEnabled,
			shuffleOrder = shuffleOrder,
			repeatMode = snapshot.repeatMode,
			progress = progress,
			positionMs = if (validIndex != C.INDEX_UNSET) snapshot.positionMs else null,
			preservePitch = preservePitch,
			playbackSpeed = snapshot.playbackSpeed
		)
	}

	private suspend fun resolveQueue(items: List<MediaItem>): List<QueueSong> {
		if (items.isEmpty()) {
			queueCache.clear()
			songCache.clear()
			return emptyList()
		}

		val ids = items.map { it.mediaId }.distinct()
		val missing = ids.filter { it !in queueCache }
		if (missing.isNotEmpty()) {
			val songs = runCatching { songRepository.getSongsByIds(missing) }
				.onFailure { Logger.w(TAG, "Could not resolve ${missing.size} songs for saved queue", it) }
				.getOrDefault(emptyList())
			songs.forEach { song ->
				songCache[song.id] = song
				queueCache[song.id] = song.toQueueSong()
			}
		}

		val queue = items.map { item ->
			queueCache[item.mediaId] ?: item.toFallbackQueueSong().also {
				queueCache[item.mediaId] = it
			}
		}

		val currentIds = ids.toSet()
		queueCache.keys.retainAll(currentIds)
		songCache.keys.retainAll(currentIds)
		return queue
	}

	private fun MediaItem.toFallbackQueueSong(): QueueSong {
		val metadata = mediaMetadata
		val durationMs = metadata.durationMs?.takeIf { it > 0L } ?: 0L
		val artist = metadata.artist?.toString()?.takeIf { it.isNotBlank() }
			?: metadata.subtitle?.toString()?.takeIf { it.isNotBlank() }
		return QueueSong(
			id = mediaId,
			title = metadata.title?.toString()?.takeIf { it.isNotBlank() } ?: mediaId,
			artistName = artist,
			albumTitle = metadata.albumTitle?.toString(),
			albumId = metadata.extras?.getString(ALBUM_ID_EXTRA),
			artists = emptyList(),
			albumArtists = emptyList(),
			duration = durationMs.milliseconds,
			coverArtId = null,
			filePath = if (mediaId.startsWith("radio_")) {
				localConfiguration?.uri?.toString()
			} else {
				null
			},
			year = null,
			playCount = 0,
			isExternal = false,
			explicitStatus = DomainExplicitStatus.Unknown,
			replayGain = null
		)
	}

	/** Writes the latest state and waits for it, for service/session teardown. */
	suspend fun flush() {
		if (closed || !hasStateToPersist) return
		baselineJob?.join()
		if (closed || !hasStateToPersist) return
		val snapshot = withContext(Dispatchers.Main.immediate) { captureSnapshot() }
		scheduledJob?.cancel()
		scheduledJob = null
		runCatching { writeSnapshot(snapshot) }
			.onFailure { Logger.w(TAG, "Could not flush playback state", it) }
	}

	/** Blocking variant for Android lifecycle callbacks such as service destroy/task removal. */
	fun flushBlocking() {
		if (closed || !hasStateToPersist) return
		if (Looper.myLooper() == Looper.getMainLooper()) {
			val snapshot = captureSnapshot()
			scheduledJob?.cancel()
			scheduledJob = null
			runBlocking {
				withTimeoutOrNull(FLUSH_TIMEOUT_MS) {
					runCatching { writeSnapshot(snapshot) }
						.onFailure { Logger.w(TAG, "Could not flush playback state", it) }
				}
			}
		} else {
			runBlocking {
				withTimeoutOrNull(FLUSH_TIMEOUT_MS) { flush() }
			}
		}
	}

	override fun close() {
		closed = true
		baselineJob?.cancel()
		baselineJob = null
		scheduledJob?.cancel()
		scheduledJob = null
		tickerJob?.cancel()
		tickerJob = null
		runCatching { player.removeListener(this) }
		ioScope.cancel()
	}

	// region Player.Listener

	override fun onTimelineChanged(timeline: Timeline, reason: Int) {
		onPlayerEvent(STRUCTURE_DEBOUNCE_MS)
	}

	override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
		onPlayerEvent(0L)
	}

	override fun onPositionDiscontinuity(
		oldPosition: Player.PositionInfo,
		newPosition: Player.PositionInfo,
		reason: Int
	) {
		onPlayerEvent(0L)
	}

	override fun onIsPlayingChanged(isPlaying: Boolean) {
		if (isPlaying) {
			if (baselineLoaded) startTicker()
		} else {
			tickerJob?.cancel()
			tickerJob = null
		}
		onPlayerEvent(0L)
	}

	override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
		onPlayerEvent(0L)
	}

	override fun onPlaybackStateChanged(playbackState: Int) {
		onPlayerEvent(0L)
	}

	override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
		onPlayerEvent(0L)
	}

	override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
		onPlayerEvent(0L)
	}

	override fun onRepeatModeChanged(repeatMode: Int) {
		onPlayerEvent(0L)
	}

	override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
		onPlayerEvent(0L)
	}

	// endregion

	private fun ShuffleOrder.toOrder(): List<Int> {
		val length = length
		if (length <= 0) return emptyList()
		val order = ArrayList<Int>(length)
		val seen = HashSet<Int>(length)
		var index = firstIndex
		while (index != C.INDEX_UNSET && index in 0 until length && seen.add(index)) {
			order.add(index)
			index = getNextIndex(index)
		}
		return order
	}
}
