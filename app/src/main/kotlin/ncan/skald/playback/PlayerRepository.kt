/*
 * Skald, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package ncan.skald.playback

import android.app.Application
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ncan.skald.R
import ncan.skald.database.dao.AlbumDao
import ncan.skald.domain.accounts.AccountSession
import ncan.skald.domain.manager.playback.AudioGainManager
import ncan.skald.preferences.PreferenceManager
import ncan.skald.domain.manager.session.DownloadManager
import ncan.skald.domain.manager.session.SessionManager
import ncan.skald.domain.manager.session.connectivity.ConnectivityManager
import ncan.skald.domain.manager.ui.SnackBarManager
import ncan.skald.domain.model.DomainAlbum
import ncan.skald.domain.model.DomainChapter
import ncan.skald.domain.model.DomainExplicitStatus
import ncan.skald.domain.model.DomainRadio
import ncan.skald.domain.model.DomainSong
import ncan.skald.domain.model.DomainSongCollection
import ncan.skald.domain.playback.AudiobookPlaybackState
import ncan.skald.domain.playback.chapterIndexAt
import ncan.skald.domain.playback.mapBookPositionToTrack
import ncan.skald.domain.playback.mapTrackPositionToBook
import ncan.skald.domain.playback.nextChapterIndex
import ncan.skald.domain.playback.previousChapterIndex
import ncan.skald.domain.repository.AudiobookBook
import ncan.skald.domain.repository.AudiobookChapterRepository
import ncan.skald.domain.repository.PlayerStateRepository
import ncan.skald.domain.repository.ProgressRepository
import ncan.skald.domain.repository.SongRepository
import ncan.skald.playback.exoplayer.ExoControllerHandler
import ncan.skald.playback.exoplayer.ExoStateHolder
import ncan.skald.playback.exoplayer.impl.cache.StreamCacheManager
import ncan.skald.playback.exoplayer.toMediaItem
import ncan.skald.ui.core.PlayerUiState
import ncan.skald.ui.core.QueueSong
import ncan.skald.ui.core.SavedQueueSnapshot
import ncan.skald.ui.core.toDomainSong
import ncan.skald.ui.core.toQueueSong
import ncan.skald.util.Logger
import java.util.WeakHashMap
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.ZERO
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds


@androidx.annotation.OptIn(UnstableApi::class)
class PlayerRepository(
	private val stateRepository: PlayerStateRepository,
	private val songRepository: SongRepository,
	private val downloadManager: DownloadManager,
	private val preferenceManager: PreferenceManager,
	private val audioGainManager: AudioGainManager,
	private val application: Application,
	private val albumDao: AlbumDao,
	private val sessionManager: SessionManager,
	private val snackBarManager: SnackBarManager,
	private val streamCacheManager: StreamCacheManager,
	private val connectivityManager: ConnectivityManager,
	private val progressRepository: ProgressRepository,
	private val audiobookChapterRepository: AudiobookChapterRepository,
	accountSession: AccountSession
) : AutoCloseable {
	private val _uiState = MutableStateFlow(PlayerUiState())
	val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

	private val _progress = MutableStateFlow(0f)
	val progress: StateFlow<Float> = _progress.asStateFlow()

	private val _audiobookState = MutableStateFlow(AudiobookPlaybackState())
	val audiobookState: StateFlow<AudiobookPlaybackState> = _audiobookState.asStateFlow()

	private val _bookPosition = MutableStateFlow(Duration.ZERO)
	val bookPosition: StateFlow<Duration> = _bookPosition.asStateFlow()

	private val hasProgressSubscribers = combine(
		_progress.subscriptionCount,
		_bookPosition.subscriptionCount
	) { progressSubs, bookSubs -> progressSubs > 0 || bookSubs > 0 }
		.distinctUntilChanged()

	@Volatile
	private var currentBook: AudiobookBook? = null

	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

	private val controllerFuture by lazy {
		MediaController.Builder(
			application,
			ExoStateHolder.newSessionToken(application)
		).buildAsync()
	}

	private val controller: MediaController?
		get() = controllerFuture
			.takeIf { it.isDone }
			?.let { runCatching { it.get() }.getOrNull() }

	private var controllerHandler: ExoControllerHandler? = null

	private val queueSongsById = HashMap<String, QueueSong>()
	private val currentSongsById = HashMap<String, DomainSong>()

	private fun rememberSongs(songs: List<DomainSong>) {
		songs.forEach { queueSongsById[it.id] = it.toQueueSong() }
	}

	private fun rememberCurrentSong(song: DomainSong) {
		currentSongsById.clear()
		currentSongsById[song.id] = song
		queueSongsById[song.id] = song.toQueueSong()
	}

	private fun retainQueueSongs(ids: Collection<String>) {
		queueSongsById.keys.retainAll(ids.toSet())
	}

	// just because I hate writing boilerplate every single line
	private fun launch(
		context: CoroutineContext = Dispatchers.Main,
		block: suspend CoroutineScope.() -> Unit
	) {
		scope.launch(
			context = context,
			block = block
		)
	}

	init {
		accountSession.track(this)
		connectService()
		observeAudiobookState()
	}

	override fun close() {
		controllerHandler?.let { handler ->
			runCatching { controller?.removeListener(handler) }
			runCatching { handler.release() }
		}
		controllerHandler = null
		runCatching { controller?.pause() }
		runCatching { MediaController.releaseFuture(controllerFuture) }
		runCatching { scope.cancel() }
	}

	private fun observeAudiobookState() = launch {
		var observedAlbumId: String? = null

		uiState
			.map { it.currentSong }
			.distinctUntilChangedBy { song -> song?.id to song?.albumId }
			.collect { song ->
				val albumId = song?.albumId
				if (song == null || albumId == null) {
					observedAlbumId = null
					currentBook = null
					_bookPosition.value = Duration.ZERO
					_audiobookState.value = AudiobookPlaybackState()
					return@collect
				}

				if (albumId != observedAlbumId) {
					observedAlbumId = albumId
					currentBook = audiobookChapterRepository.book(albumId)
				}

				val isBook = sessionManager.progress != null
				val book = currentBook
				if (book == null || book.trackIndexOf(song.id) < 0) {
					_bookPosition.value = Duration.ZERO
					_audiobookState.value = AudiobookPlaybackState(albumId = albumId, isBook = isBook)
					return@collect
				}

				val bookPos = computeBookPosition(book, song, _progress.value) ?: Duration.ZERO
				_bookPosition.value = bookPos
				_audiobookState.value = AudiobookPlaybackState(
					albumId = albumId,
					isBook = isBook,
					chapters = book.chapters,
					chapterIndex = chapterIndexAt(book.chapters, bookPos),
					bookDuration = book.duration
				)
			}
	}

	private fun computeBookPosition(
		book: AudiobookBook,
		song: DomainSong,
		fallbackProgress: Float
	): Duration? {
		// The controller knows the exact position inside the current file. Deriving it from the
		// float progress loses milliseconds, which is enough to land just before a chapter
		// boundary and make next/previous stick to the current chapter.
		val positionInTrack = controller
			?.currentPosition
			?.takeIf { it >= 0L }
			?.milliseconds
			?: (song.duration * fallbackProgress.toDouble()).coerceAtLeast(ZERO)
		return book.bookPositionFor(song.id, positionInTrack)
	}

	private fun onProgressTick(trackProgress: Float) {
		val book = currentBook ?: return
		val song = _uiState.value.currentSong ?: return
		if (book.albumId != song.albumId) return

		val bookPos = computeBookPosition(book, song, trackProgress) ?: return
		_bookPosition.value = bookPos

		val current = _audiobookState.value
		val chapterIndex = chapterIndexAt(book.chapters, bookPos)
		if (current.chapterIndex != chapterIndex || current.albumId != book.albumId) {
			_audiobookState.value = AudiobookPlaybackState(
				albumId = book.albumId,
				isBook = sessionManager.progress != null,
				chapters = book.chapters,
				chapterIndex = chapterIndex,
				bookDuration = book.duration
			)
		}
	}

	private fun currentBookPosition(): Duration {
		val book = currentBook
		val song = _uiState.value.currentSong
		if (book != null && song != null && book.albumId == song.albumId) {
			computeBookPosition(book, song, _progress.value)?.let { return it }
		}
		return _bookPosition.value
	}

	private fun seekToBookPosition(position: Duration) = launch(Dispatchers.Main.immediate) {
		val book = currentBook ?: return@launch
		val controller = controller ?: return@launch
		val clamped = position.coerceIn(Duration.ZERO, book.duration)

		val target = book.trackPositionFor(clamped) ?: return@launch

		val songId = book.tracks.getOrNull(target.trackIndex)?.songId ?: return@launch
		val itemIndex = (0 until controller.mediaItemCount).firstOrNull { index ->
			controller.getMediaItemAt(index).mediaId == songId
		} ?: return@launch

		controller.seekTo(itemIndex, target.offsetInTrack.inWholeMilliseconds)

		// The progress state of a paused player is not refreshed by the controller, so reflect the
		// new book position right away instead of waiting for playback to resume.
		_bookPosition.value = clamped
		val state = _audiobookState.value
		val newChapterIndex = chapterIndexAt(state.chapters, clamped)
		if (state.chapterIndex != newChapterIndex) {
			_audiobookState.value = state.copy(chapterIndex = newChapterIndex)
		}
	}

	fun seekToChapter(chapterIndex: Int) = launch(Dispatchers.Main.immediate) {
		val chapters = _audiobookState.value.chapters
		chapters.getOrNull(chapterIndex)?.let { seekToBookPosition(it.start) }
	}

	/** Seeks to [fraction] (0..1) of the whole book, across file boundaries. */
	fun seekToBook(fraction: Float) = launch(Dispatchers.Main.immediate) {
		val duration = _audiobookState.value.bookDuration
		if (duration <= ZERO) return@launch

		seekToBookPosition(duration * fraction.coerceIn(0f, 1f).toDouble())
	}

	fun skipBackward() = launch(Dispatchers.Main.immediate) {
		val state = _audiobookState.value
		val delta = preferenceManager.skipBackSeconds.seconds

		if (state.isBook) {
			seekToBookPosition((currentBookPosition() - delta).coerceAtLeast(ZERO))
		} else {
			val controller = controller ?: return@launch
			controller.seekTo((controller.currentPosition - delta.inWholeMilliseconds).coerceAtLeast(0L))
		}
	}

	fun skipForward() = launch(Dispatchers.Main.immediate) {
		val state = _audiobookState.value
		val delta = preferenceManager.skipForwardSeconds.seconds

		if (state.isBook) {
			seekToBookPosition((currentBookPosition() + delta).coerceAtMost(state.bookDuration))
		} else {
			val controller = controller ?: return@launch
			val duration = controller.duration
			val target = controller.currentPosition + delta.inWholeMilliseconds
			controller.seekTo(
				if (duration > 0) target.coerceAtMost(duration) else target
			)
		}
	}

	fun playNow(song: DomainSong) {
		playNowInternal(listOf(song), 0)
	}

	/**
	 * @param resume when true and [collection] is an album of a server with book progress support,
	 * playback continues from the server side listening position (unless the book is finished).
	 */
	fun playNow(collection: DomainSongCollection, startIndex: Int = 0, resume: Boolean = false) {
		launch {
			val ordered = withContext(Dispatchers.Default) {
				if (collection is DomainAlbum) {
					collection.songs.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }))
				} else {
					collection.songs
				}
			}
			playNowInternal(
				ordered,
				startIndex,
				resumeAlbumId = if (resume && collection is DomainAlbum) collection.id else null
			)
		}
	}

	fun playNow(songs: List<DomainSong>, startIndex: Int = 0) {
		playNowInternal(songs, startIndex)
	}

	private var lastQueueSnapshot: SavedQueueSnapshot? = null

	private fun playNowInternal(
		songs: List<DomainSong>,
		startIndex: Int,
		resumeAlbumId: String? = null
	) = launch {
		lastQueueSnapshot = null
		var index = startIndex.coerceIn(0, (songs.size - 1).coerceAtLeast(0))
		var startPositionMs = 0L

		if (resumeAlbumId != null && sessionManager.progress != null) {
			val progress = progressRepository.getProgress(resumeAlbumId)
			if (progress != null && !progress.isFinished && progress.currentTime > ZERO) {
				val resumePosition = mapBookPositionToTrack(
					trackDurations = songs.map { it.duration },
					position = progress.currentTime
				)
				if (resumePosition != null) {
					index = resumePosition.trackIndex
					startPositionMs = resumePosition.offsetInTrack.inWholeMilliseconds
				}
			}
		}

		val items = withContext(Dispatchers.Default) { songs.map { it.toMediaItem() } }
		rememberSongs(songs)
		songs.getOrNull(index)?.let(::rememberCurrentSong)
		if (songs.isEmpty()) {
			queueSongsById.clear()
			currentSongsById.clear()
		}

		controllerHandler?.startOrder(songs.size, index)

		controller?.let { player ->
			if (songs.isEmpty()) {
				player.clearMediaItems()
			} else {
				player.setMediaItems(items, index, startPositionMs)
				controllerHandler?.pushOrder()
				player.prepare()
				player.play()
			}
		}
		checkAndAutoFillQueue()
	}

	fun togglePlay() {
		if (!uiState.value.isPaused) {
			pause()
		} else {
			resume()
		}
	}

	fun checkAndAutoFillQueue() {
		if (!preferenceManager.autoFillQueue) return

		val state = uiState.value
		if (state.activeQueue.isEmpty()) return

		val remainingCount = state.activeQueue.size - state.activeIndex

		if (remainingCount <= 1) {
			launch {
				val randomSongs = songRepository.getRandomSongsList(1)
				appendQueue(randomSongs, notify = false)
			}
		}
	}

	fun checkDuplicate(
		songId: String,
		preferenceManager: PreferenceManager
	): Boolean {
		return !preferenceManager.shushQueueDuplicateDialog && uiState.value.queue.any { it.id == songId }
	}

	private suspend fun retrievePersistedState(): PlayerUiState {
		val savedState = stateRepository.getState().copy(isPaused = true, isLoading = false)
		savedState.queue.forEach { queueSongsById[it.id] = it }
		savedState.currentSong?.let(::rememberCurrentSong)
		_progress.value = savedState.progress
		_uiState.value = savedState.copy(progress = 0f)
		return savedState
	}

	suspend fun restoreState(controller: MediaController) {
		val savedState = retrievePersistedState()

		if (savedState.queue.isEmpty() || controller.mediaItemCount > 0) {
			controllerHandler?.updatePlaybackState()
			return
		}

		val mediaItems = withContext(Dispatchers.Default) {
			savedState.queue.map { it.toMediaItem() }
		}

		val index =
			if (savedState.currentIndex in mediaItems.indices) savedState.currentIndex else 0

		controllerHandler?.startOrder(mediaItems.size, index)

		controller.apply {
			setMediaItems(mediaItems)

			this.shuffleModeEnabled = savedState.isShuffleEnabled
			this.repeatMode = savedState.repeatMode
			this.playbackParameters = PlaybackParameters(savedState.playbackSpeed)
		}
		controllerHandler?.pushOrder()

		val songDurationMs =
			savedState.queue.getOrNull(index)?.duration?.inWholeMilliseconds ?: 0L

		val position = if (songDurationMs > 0) {
			(savedState.progress * songDurationMs).toLong()
		} else {
			0L
		}

		controller.seekTo(index, position)
		controller.prepare()
		if (!savedState.isPaused) {
			controller.play()
		}
		checkAndAutoFillQueue()
	}

	@OptIn(FlowPreview::class)
	private fun observeAndSaveState() = launch {
		uiState
			.distinctUntilChanged { old, new ->
				old.currentIndex == new.currentIndex &&
					old.queue == new.queue &&
					old.shuffleOrder == new.shuffleOrder &&
					old.isPaused == new.isPaused &&
					old.repeatMode == new.repeatMode &&
					old.isShuffleEnabled == new.isShuffleEnabled
			}
			.debounce(500.milliseconds)
			.collect { state ->
				stateRepository.setState(state.copy(progress = _progress.value))
			}
	}

	private fun connectService() {
		controllerFuture.addListener(
			{ setupController() },
			MoreExecutors.directExecutor()
		)
	}

	private fun setupController() = launch {
		controller?.let { controller ->
			controller.addListener(
				ExoControllerHandler(
					context = application,
					controller = controller,
					state = _uiState,
					progressState = _progress,
					hasProgressSubscribers = hasProgressSubscribers,
					onProgressChanged = ::onProgressTick,
					preferenceManager = preferenceManager,
					downloadManager = downloadManager,
					sessionManager = sessionManager,
					audioGainManager = audioGainManager,
					streamCacheManager = streamCacheManager,
					connectivityManager = connectivityManager,
					songForId = currentSongsById::get,
					queueSongForId = queueSongsById::get,
					rememberSong = { rememberCurrentSong(it) },
					rememberQueueSongs = ::rememberSongs,
					retainQueueSongs = ::retainQueueSongs,
					albumDao = albumDao,
					songRepository = songRepository,
					requestAutoFill = ::checkAndAutoFillQueue
				).also {
					handler -> controllerHandler = handler
					restoreState(controller)
					observeAndSaveState()
				}
			)
			downloadManager.allDownloads.first()
		}
	}

	fun addToQueueSingle(song: DomainSong, notify: Boolean = true) {
		rememberSongs(listOf(song))
		if (uiState.value.queue.isEmpty()) rememberCurrentSong(song)
		controllerHandler?.appendOrder(1)
		controller?.addMediaItem(song.toMediaItem())
		controllerHandler?.pushOrder()
		if (notify) snackBarManager.notifyAddedToQueue()
	}

	fun appendQueue(collection: DomainSongCollection, notify: Boolean = true) {
		launch {
			val ordered = withContext(Dispatchers.Default) {
				if (collection is DomainAlbum) {
					collection.songs.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }))
				} else {
					collection.songs
				}
			}
			appendQueue(ordered, notify)
		}
	}

	fun appendQueue(songs: List<DomainSong>, notify: Boolean = true) {
		launch {
			val items = withContext(Dispatchers.Default) { songs.map { it.toMediaItem() } }
			rememberSongs(songs)
			if (uiState.value.queue.isEmpty()) songs.firstOrNull()?.let(::rememberCurrentSong)
			controllerHandler?.appendOrder(songs.size)
			controller?.addMediaItems(items)
			controllerHandler?.pushOrder()
			if (notify) snackBarManager.notifyAddedToQueue()
		}
	}

	fun removeFromQueue(index: Int) {
		val normalIndex = uiState.value.normalIndex(index)
		controllerHandler?.removeOrder(index)
		controller?.removeMediaItem(normalIndex)
		controllerHandler?.pushOrder()
	}

	fun moveQueueItem(fromIndex: Int, toIndex: Int) {
		val state = uiState.value
		if (fromIndex == toIndex ||
			fromIndex !in state.activeQueue.indices ||
			toIndex !in state.activeQueue.indices
		) return

		if (state.isShuffled) {
			controllerHandler?.moveOrder(fromIndex, toIndex)
		} else {
			controller?.moveMediaItem(fromIndex, toIndex)
			controllerHandler?.clearOrder()
		}
	}

	fun clearQueue() {
		val currentState = uiState.value
		val activeQueue = currentState.activeQueue
		if (activeQueue.isEmpty()) return

		val cappedSongs = if (activeQueue.size > 500) activeQueue.take(500) else activeQueue
		val cappedIndex = currentState.activeIndex.coerceIn(0, (cappedSongs.size - 1).coerceAtLeast(0))

		val snapshot = SavedQueueSnapshot(
			songs = cappedSongs,
			activeIndex = cappedIndex,
			progress = _progress.value,
			isPaused = currentState.isPaused,
			shuffleOrder = currentState.shuffleOrder,
			isShuffleEnabled = currentState.isShuffleEnabled,
			currentSong = currentState.currentSong
		)
		lastQueueSnapshot = snapshot

		if (activeQueue.size > 1) {
			val activeIndex = currentState.activeIndex.coerceIn(0, activeQueue.size - 1)
			val activeQueueSong = activeQueue[activeIndex]
			val activeDomainSong = activeQueueSong.toDomainSong()

			rememberCurrentSong(activeDomainSong)
			retainQueueSongs(listOf(activeQueueSong.id))

			val player = controller
			if (player != null) {
				val currentMediaIdx = player.currentMediaItemIndex
				val totalCount = player.mediaItemCount
				if (totalCount > 1 && currentMediaIdx in 0 until totalCount) {
					controllerHandler?.clearOrder()
					if (currentMediaIdx + 1 < totalCount) {
						player.removeMediaItems(currentMediaIdx + 1, totalCount)
					}
					if (currentMediaIdx > 0) {
						player.removeMediaItems(0, currentMediaIdx)
					}
					controllerHandler?.pushOrder()
				}
			}
		} else {
			controllerHandler?.clearOrder()
			controller?.clearMediaItems()
			queueSongsById.clear()
			currentSongsById.clear()
		}

		snackBarManager.notifyWithAction(
			resource = R.string.notice_cleared_queue,
			actionLabelRes = R.string.action_undo,
			onAction = { _ -> restoreQueueState() }
		)
	}

	private fun restoreQueueState() = launch {
		val snapshot = lastQueueSnapshot ?: return@launch
		lastQueueSnapshot = null

		val player = controller ?: return@launch
		val domainSongs = snapshot.songs.map { it.toDomainSong() }
		rememberSongs(domainSongs)
		snapshot.currentSong?.let(::rememberCurrentSong)

		val items = withContext(Dispatchers.Default) {
			snapshot.songs.map { it.toMediaItem() }
		}

		val index = snapshot.activeIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))

		controllerHandler?.startOrder(items.size, index)

		player.apply {
			setMediaItems(items, index, 0L)
			this.shuffleModeEnabled = snapshot.isShuffleEnabled
		}

		controllerHandler?.pushOrder()

		val songDurationMs = snapshot.songs.getOrNull(index)?.duration?.inWholeMilliseconds ?: 0L
		val positionMs = if (songDurationMs > 0) {
			(snapshot.progress * songDurationMs).toLong()
		} else {
			0L
		}

		player.seekTo(index, positionMs)
		player.prepare()
		if (!snapshot.isPaused) {
			player.play()
		}
		checkAndAutoFillQueue()
	}

	fun playAt(index: Int) {
		val controller = controller ?: return

		if (index in 0 until controller.mediaItemCount) {
			controller.seekTo(index, 0L)
			controller.play()
		}
	}

	fun playNextSingle(song: DomainSong) = launch {
		val player = controller ?: return@launch
		val item = withContext(Dispatchers.Default) { song.toMediaItem() }

		val insertAt = player.nextInsertIndex()
		rememberSongs(listOf(song))

		controllerHandler?.insertOrder(insertAt, 1)
		player.addMediaItem(insertAt, item)
		controllerHandler?.pushOrder()
		snackBarManager.notifyPlayNext()
	}

	fun playNext(collection: DomainSongCollection) = launch {
		val (items, newCollection) = withContext(Dispatchers.Default) {
			val newCollection =
				if (collection is DomainAlbum) collection.songs.sortedWith(
					compareBy(
						{ it.discNumber },
						{ it.trackNumber }
					)) else collection.songs
			newCollection.map { it.toMediaItem() } to newCollection
		}
		val player = controller ?: return@launch
		val insertAt = player.nextInsertIndex()
		rememberSongs(newCollection)

		controllerHandler?.insertOrder(insertAt, items.size)
		player.addMediaItems(insertAt, items)
		controllerHandler?.pushOrder()
		snackBarManager.notifyPlayNext()
	}

	private fun MediaController.nextInsertIndex(): Int {
		val current = currentMediaItemIndex
		if (current == C.INDEX_UNSET) return 0
		val next = currentTimeline.getNextWindowIndex(
			current,
			Player.REPEAT_MODE_OFF,
			shuffleModeEnabled
		)
		return if (next == C.INDEX_UNSET) mediaItemCount else next
	}

	fun playInstantMix(seed: DomainSong) = this@PlayerRepository.launch {
		val similar = songRepository.getSimilarSongs(seed.id).getOrElse {
			Logger.e("MediaPlayer", "Failed to fetch similar songs: ${it.message}")
			snackBarManager.notify(R.string.notice_instant_mix_failed)
			return@launch
		}
		val mix = similar.filter { it.id != seed.id }
		if (mix.isEmpty()) {
			snackBarManager.notify(R.string.notice_instant_mix_empty)
			return@launch
		}
		playNowInternal(listOf(seed) + mix, 0)
	}

	fun playRadio(radio: DomainRadio) = launch {
		val radioId = "radio_${radio.name.hashCode()}"

		val dummyRadioSong = DomainSong(
			id = radioId,
			title = radio.name,
			artistName = "Live Radio",
			albumId = "radio_album",
			albumTitle = "Live Stream",
			duration = Duration.ZERO,
			trackNumber = 1,
			coverArtId = radio.coverArtId,
			artistId = "",
			parentId = "",
			comment = null,
			discNumber = null,
			isrc = emptyList(),
			year = null,
			genre = null,
			genres = emptyList(),
			moods = emptyList(),
			bpm = null,
			contributors = emptyList(),
			playCount = 0,
			userRating = 0,
			averageRating = null,
			bitRate = null,
			bitDepth = null,
			sampleRate = null,
			audioChannelCount = null,
			replayGain = null,
			fileSize = 0,
			fileExtension = "",
			mimeType = "",
			filePath = radio.streamUrl,
			starredAt = null,
			musicBrainzId = null,
			explicitStatus = DomainExplicitStatus.Unknown,
			artists = emptyList(),
			albumArtists = emptyList(),
			isExternal = false
		)

		val metadata = MediaMetadata.Builder()
			.setTitle(radio.name)
			.setArtist("Live Radio")
			.setIsPlayable(true)
			.build()

		val mediaItem = MediaItem.Builder()
			.setUri(radio.streamUrl)
			.setMediaId("radio_${radio.name.hashCode()}")
			.setMediaMetadata(metadata)
			.setLiveConfiguration(MediaItem.LiveConfiguration.Builder().build())
			.build()

		rememberSongs(listOf(dummyRadioSong))
		rememberCurrentSong(dummyRadioSong)

		controllerHandler?.startOrder(1, 0)

		controller?.let { player ->
			player.stop()
			player.clearMediaItems()
			player.setMediaItem(mediaItem)
			controllerHandler?.pushOrder()
			player.prepare()
			player.play()
		}
	}

	fun pause() = launch(Dispatchers.Main.immediate) {
		controller?.pause()
	}

	/**
	 * Pauses and writes the current queue, index and position synchronously before the account's
	 * scope is closed, so the account keeps its own saved queue.
	 */
	suspend fun prepareForAccountSwitch() = withContext(Dispatchers.Main.immediate) {
		controller?.pause()
		stateRepository.setState(
			_uiState.value.copy(
				progress = _progress.value,
				isPaused = true,
				isLoading = false
			)
		)
	}

	fun resume() = launch(Dispatchers.Main.immediate) {
		val controller = controller ?: return@launch

		if (controller.playbackState == Player.STATE_ENDED) {
			controller.seekTo(0, 0L)
		}
		controller.play()
	}

	fun next() = launch(Dispatchers.Main.immediate) {
		// Chapter navigation is book level and does not depend on the queue having a next item
		// (a single file book has no next media item but does have a next chapter).
		val state = _audiobookState.value
		if (state.hasChapters) {
			val index = nextChapterIndex(state.chapters, currentBookPosition())
			state.chapters.getOrNull(index)?.let { chapter ->
				seekToBookPosition(chapter.start)
				return@launch
			}
			// last chapter: nowhere to go
			return@launch
		}
		// books without chapters never jump files
		if (state.isBook) return@launch

		controller?.seekToNext()
	}

	fun previous() = launch(Dispatchers.Main.immediate) {
		val state = _audiobookState.value
		if (state.hasChapters) {
			val index = previousChapterIndex(state.chapters, currentBookPosition())
			state.chapters.getOrNull(index)?.let { chapter ->
				seekToBookPosition(chapter.start)
				return@launch
			}
			return@launch
		}
		// books without chapters never jump files
		if (state.isBook) return@launch

		controller?.seekToPrevious()
	}

	fun toggleShuffle() {
		val controller = controller ?: return
		controllerHandler?.startOrder(controller.mediaItemCount, controller.currentMediaItemIndex)
		controller.shuffleModeEnabled = !controller.shuffleModeEnabled
	}

	fun setShuffle(mode: Boolean) {
		val controller = controller ?: return
		controllerHandler?.startOrder(controller.mediaItemCount, controller.currentMediaItemIndex)
		controller.shuffleModeEnabled = mode
	}

	fun toggleRepeat() {
		val controller = controller ?: return

		controller.repeatMode = when (controller.repeatMode) {
			Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
			Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
			else -> Player.REPEAT_MODE_OFF
		}
	}

	fun seek(normalized: Float) = launch(Dispatchers.Main.immediate) {
		controllerHandler?.seek(normalized)
	}

	fun setPlaybackSpeed(value: Float) = launch {
		controllerHandler?.setPlaybackSpeed(value)
	}

	fun setPreservePitch(value: Boolean) = launch {
		controllerHandler?.setPreservePitch(value)
	}
}
