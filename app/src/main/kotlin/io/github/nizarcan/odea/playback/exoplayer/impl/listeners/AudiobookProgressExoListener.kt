/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer.impl.listeners

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CompletableDeferred
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.SyncManager
import io.github.nizarcan.odea.domain.manager.session.connectivity.ReachabilityFlow
import io.github.nizarcan.odea.domain.model.DomainBookProgress
import io.github.nizarcan.odea.domain.model.DomainChapter
import io.github.nizarcan.odea.domain.model.ListeningDeviceInfo
import io.github.nizarcan.odea.domain.playback.BookTransitionReason
import io.github.nizarcan.odea.domain.playback.chapterIndexAt
import io.github.nizarcan.odea.domain.playback.decideBookTransition
import io.github.nizarcan.odea.domain.playback.mapTrackPositionToBook
import io.github.nizarcan.odea.domain.repository.AudiobookChapterRepository
import io.github.nizarcan.odea.domain.repository.ProgressRepository
import io.github.nizarcan.odea.util.Logger
import io.github.nizarcan.odea.playback.exoplayer.ALBUM_ID_EXTRA
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Reports audiobook listening progress to servers implementing
 * [io.github.nizarcan.odea.domain.server.ProgressServer] (Audiobookshelf).
 *
 * A book is tracked while consecutive media items belong to the same album. The book level position
 * is computed from the album's track durations, so it is independent of the queue order.
 *
 * While playing, a listening session is kept open and synced every [SYNC_INTERVAL_MS] with the wall
 * clock time actually listened (ABS expects real listening seconds, not position deltas). When
 * offline or when a request fails, the update is queued through [SyncManager] and replayed later.
 */
class AudiobookProgressExoListener(
	private val player: Player,
	private val chapterRepository: AudiobookChapterRepository,
	private val progressRepository: ProgressRepository,
	private val sessionManager: SessionManager,
	private val syncManager: SyncManager,
	private val reachability: ReachabilityFlow,
	private val deviceInfo: ListeningDeviceInfo,
	private val onChapterChanged: (DomainChapter?) -> Unit = {}
) : Player.Listener {
	private enum class Kind { SYNC, CLOSE, FINISH }

	private data class Sample(
		val kind: Kind,
		val albumId: String,
		val position: Duration,
		val duration: Duration,
		val timeListened: Duration,
		val sessionId: String?,
		val sampledAtMs: Long = Clock.System.now().toEpochMilliseconds(),
		val ack: CompletableDeferred<Unit>? = null
	)

	/**
	 * Last observed position inside the currently tracked book, used to close/finish the book after
	 * the player already moved to a different media item.
	 */
	private data class PositionSnapshot(
		val trackIndex: Int = -1,
		val positionInTrack: Duration = Duration.ZERO
	)

	private data class TrackRef(
		val songId: String,
		val duration: Duration
	)

	private val networkScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
	private val mainScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
	private val samples = Channel<Sample>(Channel.UNLIMITED)

	@Volatile
	private var bookAlbumId: String? = null

	@Volatile
	private var sessionId: String? = null

	@Volatile
	private var tracks: List<TrackRef> = emptyList()

	@Volatile
	private var chapters: List<DomainChapter> = emptyList()

	private var lastNotifiedChapterIndex = -2

	@Volatile
	private var snapshot = PositionSnapshot()

	private var trackLoadJob: Job? = null
	private var tickerJob: Job? = null
	private var sessionStartJob: Job? = null

	@Volatile
	private var playing = false

	private var timeListenedMs = 0L
	private var lastTickMs = 0L
	private var lastSyncMs = 0L
	private var released = false

	init {
		player.addListener(this)
		networkScope.launch {
			for (sample in samples) {
				runCatching { process(sample) }
			}
		}
	}

	private fun MediaItem?.albumId(): String? =
		this?.mediaMetadata?.extras?.getString(ALBUM_ID_EXTRA)?.takeIf { it.isNotBlank() }

	private fun currentTrackIndex(): Int {
		val currentId = player.currentMediaItem?.mediaId ?: return -1
		return tracks.indexOfFirst { it.songId == currentId }
	}

	/**
	 * Remembers the position inside the current book. Must be called on the player's thread.
	 */
	private fun captureSnapshot(atEnd: Boolean = false) {
		val index = currentTrackIndex()
		if (index < 0) return

		val position = if (atEnd) {
			tracks.getOrNull(index)?.duration ?: Duration.ZERO
		} else {
			player.currentPosition.coerceAtLeast(0L).milliseconds
		}

		snapshot = PositionSnapshot(trackIndex = index, positionInTrack = position)
	}

	private fun notifyChapterIfChanged() {
		if (chapters.isEmpty()) return

		val durations = trackDurations
		if (durations.isEmpty()) return

		val trackIndex = currentTrackIndex()
		if (trackIndex < 0) return

		val position = mapTrackPositionToBook(
			trackDurations = durations,
			trackIndex = trackIndex,
			offsetInTrack = player.currentPosition.coerceAtLeast(0L).milliseconds
		)
		val chapterIndex = chapterIndexAt(chapters, position)
		if (chapterIndex == lastNotifiedChapterIndex) return

		lastNotifiedChapterIndex = chapterIndex
		onChapterChanged(chapters.getOrNull(chapterIndex))
	}

	@Volatile
	private var trackDurations: List<Duration> = emptyList()

	private fun beginBook(albumId: String) {
		bookAlbumId = albumId
		tracks = emptyList()
		trackDurations = emptyList()
		sessionId = null
		timeListenedMs = 0L
		snapshot = PositionSnapshot()

		chapters = emptyList()
		lastNotifiedChapterIndex = -2

		trackLoadJob?.cancel()
		trackLoadJob = networkScope.launch {
			val book = runCatching { chapterRepository.book(albumId) }.getOrNull()

			if (bookAlbumId == albumId) {
				val loadedTracks = book?.tracks.orEmpty().map {
					TrackRef(songId = it.songId, duration = it.duration)
				}
				tracks = loadedTracks
				trackDurations = loadedTracks.map { it.duration }
				chapters = book?.chapters.orEmpty()

				mainScope.launch {
					captureSnapshot()
					notifyChapterIfChanged()
				}
			}
		}
	}

	private fun maybeStartSession() {
		if (sessionId != null || sessionStartJob?.isActive == true) return

		val albumId = bookAlbumId ?: return
		if (!reachability.isReachable.value) return

		startSession(albumId, attempt = 0)
	}

	private fun startSession(albumId: String, attempt: Int) {
		val server = sessionManager.progress ?: return

		sessionStartJob = networkScope.launch {
			runCatching { server.startListeningSession(albumId, deviceInfo) }
				.onSuccess { session ->
					if (bookAlbumId == albumId) {
						sessionId = session.id
						Logger.i(TAG, "Started listening session ${session.id} for $albumId")

						// the playback was already paused while the session was being created (slow
						// /play): send one sync so the session is not left empty on the server
						if (!playing) {
							mainScope.launch {
								if (bookAlbumId == albumId && sessionId == session.id) {
									captureSnapshot()
									emit(Kind.SYNC)
								}
							}
						}
					}
				}
				.onFailure { error ->
					Logger.w(
						TAG,
						"Could not start listening session for $albumId (attempt ${attempt + 1})",
						error
					)

					if (attempt < MAX_SESSION_START_ATTEMPTS && playing) {
						networkScope.launch {
							delay(SESSION_RETRY_DELAY_MS)
							if (bookAlbumId == albumId && sessionId == null && playing) {
								startSession(albumId, attempt + 1)
							}
						}
					}
				}
		}
	}

	private fun leaveBook(finished: Boolean) {
		if (bookAlbumId == null) return

		emit(if (finished) Kind.FINISH else Kind.CLOSE)
		resetBook()
	}

	private fun resetBook() {
		trackLoadJob?.cancel()
		trackLoadJob = null
		sessionStartJob?.cancel()
		sessionStartJob = null
		stopTicker()

		bookAlbumId = null
		sessionId = null
		tracks = emptyList()
		chapters = emptyList()
		lastNotifiedChapterIndex = -2
		timeListenedMs = 0L
		snapshot = PositionSnapshot()
		onChapterChanged(null)
	}

	private fun emit(
		kind: Kind,
		ack: CompletableDeferred<Unit>? = null
	) {
		val albumId = bookAlbumId ?: run {
			ack?.complete(Unit)
			return
		}

		// nothing has been played yet (e.g. a restored but paused queue): never create progress or
		// listening sessions out of thin air, only close an already started session
		if (timeListenedMs <= 0L && kind != Kind.FINISH && sessionId == null) {
			ack?.complete(Unit)
			return
		}

		val items = tracks
		if (items.isEmpty()) {
			ack?.complete(Unit)
			return
		}

		val durations = items.map { it.duration }
		val total = durations.fold(Duration.ZERO) { acc, track -> acc + track }
		val snap = snapshot
		val trackIndex = if (snap.trackIndex in durations.indices) {
			snap.trackIndex
		} else {
			currentTrackIndex()
		}
		if (trackIndex !in durations.indices) {
			ack?.complete(Unit)
			return
		}

		val effectivePosition = if (kind == Kind.FINISH) {
			total
		} else {
			mapTrackPositionToBook(
				trackDurations = durations,
				trackIndex = trackIndex,
				offsetInTrack = snap.positionInTrack
			)
		}
		val listened = timeListenedMs.coerceAtLeast(0L).milliseconds

		timeListenedMs = 0L

		val sent = samples.trySend(
			Sample(
				kind = kind,
				albumId = albumId,
				position = effectivePosition,
				duration = total,
				timeListened = listened,
				sessionId = sessionId,
				ack = ack
			)
		)
		if (!sent.isSuccess) ack?.complete(Unit)

		progressRepository.remember(
			DomainBookProgress(
				albumId = albumId,
				currentTime = effectivePosition,
				duration = total,
				progress = if (total > Duration.ZERO) {
					(effectivePosition / total).toFloat().coerceIn(0f, 1f)
				} else {
					0f
				},
				isFinished = kind == Kind.FINISH,
				lastUpdate = Clock.System.now()
			)
		)
	}

	private suspend fun process(sample: Sample) {
		try {
			processInternal(sample)
		} finally {
			sample.ack?.complete(Unit)
		}
	}

	private suspend fun processInternal(sample: Sample) {
		val durationMs = sample.duration.inWholeMilliseconds.coerceAtLeast(0L)
		val fraction = if (durationMs > 0L) {
			(sample.position.inWholeMilliseconds.toDouble() / durationMs).toFloat().coerceIn(0f, 1f)
		} else {
			0f
		}
		// Keep the local position current even if the server update fails or is queued offline.
		progressRepository.updateLocalProgress(
			DomainBookProgress(
				albumId = sample.albumId,
				currentTime = sample.position,
				duration = sample.duration,
				progress = fraction,
				isFinished = sample.kind == Kind.FINISH,
				lastUpdate = kotlin.time.Instant.fromEpochMilliseconds(sample.sampledAtMs)
			)
		)

		val server = sessionManager.progress ?: return
		val online = reachability.isReachable.value

		when (sample.kind) {
			Kind.SYNC -> {
				if (online && sample.sessionId != null) {
					runCatching {
						server.syncListeningSession(
							sessionId = sample.sessionId,
							currentTime = sample.position,
							timeListened = sample.timeListened,
							duration = sample.duration
						)
					}.onSuccess {
						syncManager.clearQueuedProgress(sample.albumId)
					}.onFailure {
						queue(sample)
					}
				} else if (online) {
					runCatching {
						server.updateProgress(
							albumId = sample.albumId,
							currentTime = sample.position,
							duration = sample.duration,
							isFinished = false
						)
					}.onSuccess {
						syncManager.clearQueuedProgress(sample.albumId)
					}.onFailure {
						queue(sample)
					}
				} else {
					queue(sample)
				}
			}

			Kind.CLOSE -> {
				if (online && sample.sessionId != null) {
					runCatching {
						server.closeListeningSession(
							sessionId = sample.sessionId,
							currentTime = sample.position,
							timeListened = sample.timeListened
						)
					}.onFailure { queue(sample) }
				} else if (online) {
					runCatching {
						server.updateProgress(
							albumId = sample.albumId,
							currentTime = sample.position,
							duration = sample.duration,
							isFinished = false
						)
					}.onFailure { queue(sample) }
				} else {
					queue(sample)
				}

				progressRepository.refreshFromServer()
			}

			Kind.FINISH -> {
				if (online) {
					runCatching {
						server.updateProgress(
							albumId = sample.albumId,
							currentTime = sample.duration,
							duration = sample.duration,
							isFinished = true
						)
					}.onSuccess {
						syncManager.clearQueuedProgress(sample.albumId)
					}.onFailure {
						queue(sample)
					}

					if (sample.sessionId != null) {
						runCatching {
							server.closeListeningSession(
								sessionId = sample.sessionId,
								currentTime = sample.duration,
								timeListened = sample.timeListened
							)
						}
					}
				} else {
					queue(sample)
				}

				progressRepository.refreshFromServer()
			}
		}
	}

	private fun queue(sample: Sample) {
		syncManager.enqueueProgress(
			albumId = sample.albumId,
			currentTime = sample.position,
			duration = sample.duration,
			isFinished = sample.kind == Kind.FINISH,
			updatedAtMs = sample.sampledAtMs
		)
	}

	private fun startTicker() {
		if (tickerJob?.isActive == true) return

		lastTickMs = Clock.System.now().toEpochMilliseconds()
		lastSyncMs = lastTickMs

		tickerJob = mainScope.launch {
			while (isActive) {
				delay(TICK_INTERVAL_MS)

				val now = Clock.System.now().toEpochMilliseconds()
				val elapsed = (now - lastTickMs).coerceAtLeast(0L)
				lastTickMs = now

				if (player.isPlaying) {
					captureSnapshot()
					notifyChapterIfChanged()
					timeListenedMs += elapsed

					if (now - lastSyncMs >= SYNC_INTERVAL_MS) {
						lastSyncMs = now
						emit(Kind.SYNC)
					}
				}
			}
		}
	}

	private fun stopTicker() {
		tickerJob?.cancel()
		tickerJob = null
	}

	override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
		if (sessionManager.progress == null) return

		val decision = decideBookTransition(
			previousAlbumId = bookAlbumId,
			previousTrackDurations = tracks.map { it.duration },
			previousTrackIndex = snapshot.trackIndex,
			previousPositionInTrack = snapshot.positionInTrack,
			newAlbumId = mediaItem.albumId(),
			reason = reason.toBookTransitionReason()
		)

		if (decision.keepBook) {
			// another track of the same book: same listening session, just move the snapshot
			captureSnapshot()
			return
		}

		if (decision.closePrevious) {
			leaveBook(finished = decision.finishPrevious)
		}

		decision.beginAlbumId?.let(::beginBook)
	}

	private fun Int.toBookTransitionReason(): BookTransitionReason = when (this) {
		Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
		Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> BookTransitionReason.AUTO_ADVANCE

		Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> BookTransitionReason.USER_SKIP

		else -> BookTransitionReason.QUEUE_CHANGED
	}

	override fun onIsPlayingChanged(isPlaying: Boolean) {
		playing = isPlaying
		if (sessionManager.progress == null) return

		if (isPlaying) {
			maybeStartSession()
			startTicker()
		} else {
			if (tickerJob?.isActive == true) {
				val now = Clock.System.now().toEpochMilliseconds()
				timeListenedMs += (now - lastTickMs).coerceIn(0L, SYNC_INTERVAL_MS)
			}
			stopTicker()
			captureSnapshot()
			emit(Kind.SYNC)
		}
	}

	override fun onPlaybackStateChanged(playbackState: Int) {
		if (sessionManager.progress == null) return

		when (playbackState) {
			Player.STATE_ENDED -> {
				captureSnapshot(atEnd = true)

				val decision = decideBookTransition(
					previousAlbumId = bookAlbumId,
					previousTrackDurations = tracks.map { it.duration },
					previousTrackIndex = snapshot.trackIndex,
					previousPositionInTrack = snapshot.positionInTrack,
					newAlbumId = null,
					reason = BookTransitionReason.ENDED
				)

				if (decision.closePrevious) {
					leaveBook(finished = decision.finishPrevious)
				}
			}

			Player.STATE_IDLE -> {
				stopTicker()
				leaveBook(finished = false)
			}
		}
	}

	override fun onPositionDiscontinuity(
		oldPosition: Player.PositionInfo,
		newPosition: Player.PositionInfo,
		reason: Int
	) {
		if (sessionManager.progress == null) return

		if (oldPosition.mediaItemIndex != newPosition.mediaItemIndex) {
			// the player already points at the new item; remember exactly where the item that is
			// ending stopped so closing/finishing the previous book uses the right position
			val oldMediaId = runCatching {
				player.getMediaItemAt(oldPosition.mediaItemIndex).mediaId
			}.getOrNull()
			val oldTrackIndex = tracks.indexOfFirst { it.songId == oldMediaId }

			if (oldTrackIndex >= 0) {
				snapshot = PositionSnapshot(
					trackIndex = oldTrackIndex,
					positionInTrack = oldPosition.positionMs.coerceAtLeast(0L).milliseconds
				)
			}
			return
		}

		captureSnapshot()
		notifyChapterIfChanged()

		if (reason == Player.DISCONTINUITY_REASON_SEEK && bookAlbumId != null) {
			emit(Kind.SYNC)
		}
	}

	/**
	 * Closes the current listening session before the account scope is torn down, so Audiobookshelf
	 * records the listened time and does not keep an abandoned session open.
	 */
	suspend fun flushForSwitch() {
		if (released) return

		val ack = CompletableDeferred<Unit>()
		withContext(Dispatchers.Main.immediate) {
			stopTicker()
			captureSnapshot()
			emit(Kind.CLOSE, ack = ack)
		}
		withTimeoutOrNull(4_000) { ack.await() }
	}

	fun release() {
		if (released) return
		released = true

		stopTicker()
		trackLoadJob?.cancel()
		trackLoadJob = null
		sessionStartJob?.cancel()
		sessionStartJob = null
		captureSnapshot()
		emit(Kind.CLOSE)
		samples.close()
		player.removeListener(this)
		mainScope.cancel()
	}

	private companion object {
		const val TAG = "AudiobookProgress"
		const val TICK_INTERVAL_MS = 1_000L
		const val SYNC_INTERVAL_MS = 15_000L
		const val MAX_SESSION_START_ATTEMPTS = 2
		const val SESSION_RETRY_DELAY_MS = 5_000L
	}
}
