/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige, Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.playback.exoplayer.impl.library

import android.content.Context
import android.os.Bundle
import android.os.Process
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.database.dao.AlbumDao
import io.github.nizarcan.odea.database.dao.ArtistDao
import io.github.nizarcan.odea.database.dao.AudiobookDao
import io.github.nizarcan.odea.database.dao.PlaylistDao
import io.github.nizarcan.odea.database.dao.RadioDao
import io.github.nizarcan.odea.database.dao.SongDao
import io.github.nizarcan.odea.database.entity.AlbumEntity
import io.github.nizarcan.odea.database.entity.ArtistEntity
import io.github.nizarcan.odea.database.entity.PlaylistEntity
import io.github.nizarcan.odea.database.entity.RadioEntity
import io.github.nizarcan.odea.database.mapper.toDomainModel
import io.github.nizarcan.odea.domain.accounts.Account
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.accounts.AccountSessions
import io.github.nizarcan.odea.domain.accounts.AccountStore
import io.github.nizarcan.odea.domain.accounts.ServerTypeLabel
import io.github.nizarcan.odea.domain.manager.session.PlaylistVisibility
import io.github.nizarcan.odea.domain.manager.session.SessionManager
import io.github.nizarcan.odea.domain.manager.session.SessionState
import io.github.nizarcan.odea.domain.model.DomainAlbum
import io.github.nizarcan.odea.domain.model.DomainArtist
import io.github.nizarcan.odea.domain.model.DomainExplicitStatus
import io.github.nizarcan.odea.domain.model.DomainPlaylist
import io.github.nizarcan.odea.domain.model.DomainSong
import io.github.nizarcan.odea.domain.model.audiobook.DomainBook
import io.github.nizarcan.odea.domain.model.settings.ExplicitContentPlayback
import io.github.nizarcan.odea.domain.playback.mapBookPositionToTrack
import io.github.nizarcan.odea.domain.repository.AuthorRepository
import io.github.nizarcan.odea.domain.repository.CollectionRepository
import io.github.nizarcan.odea.domain.repository.PlayerStateRepository
import io.github.nizarcan.odea.domain.repository.ProgressRepository
import io.github.nizarcan.odea.domain.repository.SearchRepository
import io.github.nizarcan.odea.domain.repository.SeriesRepository
import io.github.nizarcan.odea.playback.exoplayer.ExoStateHolder
import io.github.nizarcan.odea.playback.exoplayer.impl.BetterShuffleOrder
import io.github.nizarcan.odea.playback.exoplayer.impl.cache.OdeaDataSource.Companion.buildCoverUri
import io.github.nizarcan.odea.playback.exoplayer.toMediaItem
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.ui.core.PlayerUiState
import io.github.nizarcan.odea.util.Logger
import org.koin.core.scope.Scope
import java.text.Collator

/**
 * Serves Android Auto's native media UI (and other media browsers) without an Activity or
 * ViewModel.
 *
 * The playback service owns one media session for the whole process, so this callback is not tied
 * to an account: every call resolves the active [AccountSession] and reads that account's database.
 * The Accounts tab switches the active account in place, and the session stays connected.
 */
@UnstableApi
internal class CarMediaLibraryCallback(
	private val context: Context,
	private val scope: CoroutineScope,
	private val accountSessions: AccountSessions,
	private val accountStore: AccountStore,
	private val holder: () -> ExoStateHolder?,
	/** Attaches the active account's player to the session right away (after a switch). */
	private val attachPlayer: () -> Unit
) : MediaLibrarySession.Callback {
	private companion object {
		const val TAG = "CarMediaLibrary"
		const val ALL = Int.MAX_VALUE
		const val SEARCH_LIMIT = 100
		const val ZERO_WIDTH_SPACE = "\u200B"
	}

	/** Everything a call needs from one account, resolved lazily from its Koin scope. */
	private class Library(val account: AccountSession) {
		private val koin: Scope = account.scope

		val albumDao: AlbumDao by lazy { koin.get() }
		val artistDao: ArtistDao by lazy { koin.get() }
		val songDao: SongDao by lazy { koin.get() }
		val playlistDao: PlaylistDao by lazy { koin.get() }
		val radioDao: RadioDao by lazy { koin.get() }
		val audiobookDao: AudiobookDao by lazy { koin.get() }
		val sessionManager: SessionManager by lazy { koin.get() }
		val playlistVisibility: PlaylistVisibility by lazy { koin.get() }
		val preferenceManager: PreferenceManager by lazy { koin.get() }
		val collectionRepository: CollectionRepository by lazy { koin.get() }
		val searchRepository: SearchRepository by lazy { koin.get() }
		val stateRepository: PlayerStateRepository by lazy { koin.get() }
		val progressRepository: ProgressRepository by lazy { koin.get() }
		val authorRepository: AuthorRepository by lazy { koin.get() }
		val seriesRepository: SeriesRepository by lazy { koin.get() }

		/** Audiobookshelf: books with server side progress instead of albums and songs. */
		val isBook: Boolean
			get() = sessionManager.progress != null

		val authenticated: Boolean
			get() = account.accountId != null &&
				sessionManager.sessionState.value is SessionState.Authenticated
	}

	private fun library() = Library(accountSessions.current.value)


	// Keep the notified search count and subsequent pages consistent, bounded per controller.
	private val searches =
		java.util.concurrent.ConcurrentHashMap<MediaSession.ControllerInfo, Pair<String, List<MediaItem>>>()

	@Volatile
	private var pendingResumeListener: Pair<Player, Player.Listener>? = null

	override fun onConnect(
		session: MediaSession,
		controller: MediaSession.ControllerInfo
	): MediaSession.ConnectionResult = MediaSession.ConnectionResult.accept(
		MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
			.add(SessionCommand(ExoStateHolder.COMMAND_SHUFFLE, Bundle.EMPTY))
			.add(SessionCommand(ExoStateHolder.COMMAND_SHUFFLE_STATE, Bundle.EMPTY))
			.add(SessionCommand(ExoStateHolder.COMMAND_REPEAT, Bundle.EMPTY))
			.add(SessionCommand(ExoStateHolder.COMMAND_SKIP_BACK, Bundle.EMPTY))
			.add(SessionCommand(ExoStateHolder.COMMAND_SKIP_FORWARD, Bundle.EMPTY))
			.build(),
		MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
	)

	override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
		searches.remove(controller)
	}

	override fun onCustomCommand(
		session: MediaSession,
		controller: MediaSession.ControllerInfo,
		customCommand: SessionCommand,
		args: Bundle
	): ListenableFuture<SessionResult> = Futures.immediateFuture(
		holder()?.handleCustomCommand(session, customCommand.customAction, args)
			?: SessionResult(SessionError.ERROR_INVALID_STATE)
	)

	// region browsing

	override fun onGetLibraryRoot(
		session: MediaLibrarySession,
		browser: MediaSession.ControllerInfo,
		params: LibraryParams?
	): ListenableFuture<LibraryResult<MediaItem>> {
		val extras = Bundle().apply {
			putBoolean("android.media.browse.SEARCH_SUPPORTED", true)
			putInt(
				MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
				MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
			)
			putInt(
				MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
				MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
			)
		}
		return Futures.immediateFuture(
			LibraryResult.ofItem(
				folder(CarMediaIds.ROOT, context.getString(R.string.app_name)),
				LibraryParams.Builder().setExtras(extras).build()
			)
		)
	}

	override fun onGetChildren(
		session: MediaLibrarySession,
		browser: MediaSession.ControllerInfo,
		parentId: String,
		page: Int,
		pageSize: Int,
		params: LibraryParams?
	): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
		val node = CarMediaIds.node(parentId)
		// the tab bar and the account list must work while signed out, to switch away from it
		val requiresAuth = node != CarMediaIds.ROOT && node != CarMediaIds.ACCOUNTS

		return libraryFuture(requiresAuth) { library ->
			require(page >= 0 && pageSize > 0)
			val children = children(library, node, page, pageSize)
			// paged lists are already a single page
			val paged = if (node == CarMediaIds.ALBUMS) children else children.carPage(page, pageSize)
			LibraryResult.ofItemList(paged, params)
		}
	}

	/** [CarMediaIds.ALBUMS] returns only the requested page, everything else the full list. */
	private suspend fun children(
		library: Library,
		parentId: String,
		page: Int,
		pageSize: Int
	): List<MediaItem> = when (parentId) {
		CarMediaIds.ROOT -> tabs(library)
		CarMediaIds.ACCOUNTS -> accounts(library)
		CarMediaIds.RECENT -> if (library.isBook) {
			books(library, library.albumDao.getRecentAlbums())
		} else {
			library.albumDao.getRecentAlbums().map(::albumItem)
		}

		CarMediaIds.ALBUMS -> albumsPage(library, page, pageSize)
		CarMediaIds.ARTISTS -> if (library.isBook) authors(library) else alphabetical(
			library.artistDao.getArtistsPage(ALL, 0).map(::artistItem)
		)

		CarMediaIds.PLAYLISTS -> alphabetical(
			library.playlistDao.getPlaylistsPage(ALL, 0, library.playlistVisibility.owner)
				.map(::playlistItem)
		)

		CarMediaIds.RADIOS -> library.radioDao.getAllRadios().map(::radioItem)
		CarMediaIds.SERIES -> library.seriesRepository.series.first().map { series ->
			folder(
				id = CarMediaIds.item(CarMediaIds.SERIES_ITEM, series.id),
				title = series.name,
				artworkUri = series.books.firstNotNullOfOrNull { it.coverArtId }?.buildCoverUri(),
				childStyle = Style.Grid
			)
		}

		else -> {
			val id = CarMediaIds.parse(parentId) ?: throw IllegalArgumentException(parentId)
			when (id.type) {
				CarMediaIds.ALBUM -> albumSongs(library, id.id)
					.filter { library.allowed(it) }
					.map { songItem(it, albumId = id.id) }

				CarMediaIds.ARTIST -> if (library.isBook) {
					bookItems(library.authorRepository.author(id.id).first()?.books.orEmpty())
				} else {
					alphabetical(
						library.albumDao.getAlbumsByArtistId(id.id, ALL, 0).map(::albumItem)
					)
				}

				CarMediaIds.PLAYLIST -> playlistSongs(library, id.id)
					.mapIndexedNotNull { position, song ->
						song.takeIf { library.allowed(it) }?.let {
							songItem(it, playlistId = id.id, position = position)
						}
					}

				CarMediaIds.SERIES_ITEM -> bookItems(
					library.seriesRepository.series(id.id).first()?.books.orEmpty()
				)

				else -> throw IllegalArgumentException("Not a browsable item")
			}
		}
	}

	private fun tabs(library: Library): List<MediaItem> = CarMediaIds.TABS
		.map { requireNotNull(catalogFolder(it, library)) }

	/**
	 * Albums (or books) after the Playlists/Radios (or Series) folders, paged in the database so
	 * large libraries are never loaded at once.
	 */
	private suspend fun albumsPage(library: Library, page: Int, pageSize: Int): List<MediaItem> {
		val folders = if (library.isBook) {
			listOf(CarMediaIds.SERIES)
		} else {
			listOfNotNull(
				CarMediaIds.PLAYLISTS,
				CarMediaIds.RADIOS.takeIf { library.sessionManager.radio != null }
			)
		}.map { requireNotNull(catalogFolder(it, library)) }

		val start = page.toLong() * pageSize
		val head = folders.carPage(page, pageSize)
		val albumOffset = (start - folders.size).coerceAtLeast(0)
		val albumLimit = pageSize - head.size
		if (albumLimit <= 0) return head

		val albums = library.albumDao.getBrowsableAlbums(albumLimit, albumOffset)
		return head + if (library.isBook) books(library, albums) else albums.map(::albumItem)
	}

	private suspend fun authors(library: Library): List<MediaItem> {
		val covers = library.audiobookDao.getAuthors().first()
			.associate { it.artistId to it.coverArtId }
		return alphabetical(
			library.authorRepository.authors.first().map { author ->
				folder(
					id = CarMediaIds.item(CarMediaIds.ARTIST, author.id),
					title = author.name,
					artworkUri = (covers[author.id] ?: author.books.firstNotNullOfOrNull { it.coverArtId })
						?.buildCoverUri(),
					mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
					childStyle = Style.Grid
				)
			}
		)
	}

	// endregion

	// region accounts

	private fun accounts(library: Library): List<MediaItem> {
		val activeId = library.account.accountId
		return accountStore.accounts.map { account ->
			// grid tiles only fit a word or two; the title is the account name (the host by default)
			val details = if (account.id == activeId) {
				context.getString(R.string.account_active)
			} else {
				context.getString(account.typeLabel.stringRes())
			}

			MediaItem.Builder()
				.setMediaId(CarMediaIds.item(CarMediaIds.ACCOUNT, account.id))
				.setMediaMetadata(
					MediaMetadata.Builder()
						.setTitle(account.label)
						.setSubtitle(details)
						// "playing" an account switches to it and resumes its last playback
						.setIsBrowsable(false)
						.setIsPlayable(true)
						.setMediaType(MediaMetadata.MEDIA_TYPE_MIXED)
						.setArtworkUri(
							resourceUri(
								if (account.isAudiobook) R.drawable.ic_car_books else R.drawable.ic_car_library
							)
						)
						.build()
				)
				.build()
		}
	}

	/**
	 * Makes [accountId] the active account (the phone UI follows). The session keeps its connection
	 * and the service attaches the new account's player. The tab bar is refreshed with the new
	 * account's tabs; since the Accounts tab title changes per account (see [accountsTabTitle]),
	 * going back from Now Playing lands on the first tab.
	 */
	private suspend fun switchAccount(session: MediaLibrarySession, accountId: String) {
		val account = requireNotNull(accountStore.account(accountId)) { "Unknown account" }

		val previous = accountSessions.current.value.accountId
		if (previous != accountId) {
			withContext(Dispatchers.Main) { accountSessions.switchTo(accountId) }
			if (accountSessions.current.value.accountId != accountId) {
				throw SwitchFailedException(account)
			}
			withContext(Dispatchers.Main) { notifyAccountChanged(session, previous) }
		}
	}

	private class SwitchFailedException(account: Account) :
		Exception("Could not switch to ${account.label}")

	private fun ServerTypeLabel.stringRes(): Int = when (this) {
		ServerTypeLabel.Audiobookshelf -> R.string.account_type_audiobookshelf
		ServerTypeLabel.Navidrome -> R.string.account_type_navidrome
		ServerTypeLabel.Subsonic -> R.string.account_type_subsonic
		ServerTypeLabel.Jellyfin -> R.string.account_type_jellyfin
	}

	/** Refreshes everything whose content depends on the active account. */
	private fun notifyAccountChanged(session: MediaLibrarySession, previousAccountId: String?) {
		val current = accountSessions.current.value.accountId
		val tabs = CarMediaIds.TABS.flatMap {
			listOf(CarMediaIds.tab(it, previousAccountId), CarMediaIds.tab(it, current))
		}
		val ids = listOf(CarMediaIds.ROOT) + tabs + listOf(
			CarMediaIds.PLAYLISTS,
			CarMediaIds.RADIOS,
			CarMediaIds.SERIES
		) + accountStore.accounts.map { CarMediaIds.item(CarMediaIds.ACCOUNT, it.id) }
		ids.distinct().forEach { session.notifyChildrenChanged(it, ALL, null) }
	}

	// endregion

	override fun onGetItem(
		session: MediaLibrarySession,
		browser: MediaSession.ControllerInfo,
		mediaId: String
	): ListenableFuture<LibraryResult<MediaItem>> = libraryFuture(
		requiresAuth = CarMediaIds.node(mediaId).let { node ->
			node != CarMediaIds.ROOT && node != CarMediaIds.ACCOUNTS &&
				CarMediaIds.parse(node)?.type != CarMediaIds.ACCOUNT
		}
	) { library ->
		val item = catalogFolder(CarMediaIds.node(mediaId), library) ?: run {
			val id = requireNotNull(CarMediaIds.parse(mediaId))
			when (id.type) {
				CarMediaIds.SONG -> library.songDao.getSongById(id.id)?.toDomainModel()
					?.takeIf { library.allowed(it) }
					?.let { songItem(it, id.albumId, id.playlistId, id.position) }

				CarMediaIds.ALBUM, CarMediaIds.BOOK -> library.albumDao.getAlbumEntityById(id.id)
					?.let { if (library.isBook) books(library, listOf(it)).single() else albumItem(it) }

				CarMediaIds.ARTIST -> library.artistDao.getArtistById(id.id)?.let(::artistItem)
				CarMediaIds.PLAYLIST -> library.playlistDao.getPlaylistEntityById(id.id)
					?.let(::playlistItem)

				CarMediaIds.RADIO -> library.radioDao.getRadioById(id.id)?.let(::radioItem)
				CarMediaIds.SERIES_ITEM -> library.audiobookDao.getSeriesById(id.id)?.let {
					folder(mediaId, it.name, childStyle = Style.Grid)
				}

				CarMediaIds.ACCOUNT -> accounts(library).firstOrNull { it.mediaId == mediaId }
				else -> null
			}
		}
		LibraryResult.ofItem(requireNotNull(item), null)
	}

	// region search

	override fun onSearch(
		session: MediaLibrarySession,
		browser: MediaSession.ControllerInfo,
		query: String,
		params: LibraryParams?
	): ListenableFuture<LibraryResult<Void>> = libraryFuture { library ->
		val results = search(library, query)
		searches[browser] = query to results
		withContext(Dispatchers.Main) {
			session.notifySearchResultChanged(browser, query, results.size, params)
		}
		LibraryResult.ofVoid(params)
	}

	override fun onGetSearchResult(
		session: MediaLibrarySession,
		browser: MediaSession.ControllerInfo,
		query: String,
		page: Int,
		pageSize: Int,
		params: LibraryParams?
	): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = libraryFuture { library ->
		val results = searches[browser]?.takeIf { it.first == query }?.second
			?: search(library, query)
		LibraryResult.ofItemList(results.carPage(page, pageSize), params)
	}

	private suspend fun search(library: Library, query: String): List<MediaItem> {
		val trimmed = query.trim()
		if (trimmed.isEmpty()) return emptyList()

		if (library.isBook) {
			val books = books(library, library.albumDao.searchAlbumsPage(trimmed, SEARCH_LIMIT, 0))
			val authorIds = library.audiobookDao.getAllAuthorIds().toHashSet()
			val authors = library.artistDao.searchArtistsPage(trimmed, SEARCH_LIMIT, 0)
				.filter { it.artistId in authorIds }
				.map { artistItem(it, childStyle = Style.Grid) }
			return (books + authors).take(SEARCH_LIMIT)
		}

		val results = library.searchRepository.search(trimmed)
		return (results.filterIsInstance<DomainSong>().filter { library.allowed(it) }.map { songItem(it) } +
			results.filterIsInstance<DomainAlbum>().map(::albumItem) +
			results.filterIsInstance<DomainArtist>().map(::artistItem) +
			results.filterIsInstance<DomainPlaylist>().map(::playlistItem))
			.take(SEARCH_LIMIT)
	}

	// endregion

	// region playback requests

	override fun onAddMediaItems(
		mediaSession: MediaSession,
		controller: MediaSession.ControllerInfo,
		mediaItems: List<MediaItem>
	): ListenableFuture<List<MediaItem>> = future {
		if (controller.isOwnApp() && mediaItems.all { it.localConfiguration != null }) {
			mediaItems
		} else {
			val library = library()
			check(library.authenticated)
			mediaItems.flatMap { resolve(library, it) }
		}
	}

	override fun onSetMediaItems(
		mediaSession: MediaSession,
		controller: MediaSession.ControllerInfo,
		mediaItems: List<MediaItem>,
		startIndex: Int,
		startPositionMs: Long
	): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = future {
		// the phone's own queue (and radio URLs) pass through; browsers send catalog ids only
		if (controller.isOwnApp() && mediaItems.all { it.localConfiguration != null }) {
			return@future MediaSession.MediaItemsWithStartPosition(
				mediaItems,
				startIndex,
				startPositionMs
			)
		}

		mediaItems.singleOrNull()?.mediaId?.let(CarMediaIds::parse)
			?.takeIf { it.type == CarMediaIds.ACCOUNT }
			?.let { return@future switchAndResume(mediaSession as MediaLibrarySession, it.id) }

		val library = library()
		check(library.authenticated)

		val selected = mediaItems.getOrNull(startIndex.takeIf { it != C.INDEX_UNSET } ?: 0)
		val id = selected?.mediaId?.let(CarMediaIds::parse)

		val searchQuery = selected?.requestMetadata?.searchQuery
		if (mediaItems.size == 1) {
			when {
				id != null && id.isBook(library) -> return@future bookStart(library, id.id)

				id != null && id.type == CarMediaIds.RADIO -> {
					val radio = requireNotNull(library.radioDao.getRadioById(id.id))
					return@future MediaSession.MediaItemsWithStartPosition(
						listOf(radioPlaybackItem(radio)),
						0,
						C.TIME_UNSET
					)
				}

				library.isBook && searchQuery != null ->
					findBook(library, searchQuery)?.let { return@future bookStart(library, it) }
			}
		}

		val songs = when {
			mediaItems.size == 1 && id?.type == CarMediaIds.SONG && id.playlistId != null ->
				playlistSongs(library, id.playlistId)

			mediaItems.size == 1 && id?.type == CarMediaIds.SONG && id.albumId != null ->
				albumSongs(library, id.albumId)

			else -> mediaItems.flatMap { resolveSongs(library, it) }
		}
		val entries = songs.withIndex().filter { library.allowed(it.value) }
		require(entries.isNotEmpty()) { "No playable results" }

		val selectedId = id?.id ?: selected?.mediaId
		// a playlist can contain the same song more than once; keep the selected occurrence
		val exactIndex = entries.indexOfFirst {
			it.value.id == selectedId &&
				(id?.playlistId == null || id.position == null || it.index == id.position)
		}
		val index = if (exactIndex >= 0) exactIndex else {
			entries.indexOfFirst { it.value.id == selectedId }.coerceAtLeast(0)
		}

		MediaSession.MediaItemsWithStartPosition(
			entries.map { it.value.toMediaItem() },
			index,
			startPositionMs
		)
	}

	override fun onPlaybackResumption(
		mediaSession: MediaSession,
		controller: MediaSession.ControllerInfo,
		isForPlayback: Boolean
	): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = future {
		// If the process is still alive, keep the live queue instead of overwriting it with an
		// older persisted snapshot.
		livePlayback()?.let { return@future it }

		val library = library()
		check(library.authenticated)
		resume(library, restoreModes = isForPlayback)
	}

	/**
	 * The live player's queue, when this process already has one loaded. Used so a reconnect
	 * doesn't replace a newer in-memory queue/position with a stale persisted snapshot.
	 */
	private suspend fun livePlayback(): MediaSession.MediaItemsWithStartPosition? =
		withContext(Dispatchers.Main) {
			val player = holder()?.takeIf { it.isPlayerReady }?.player
				?: return@withContext null
			if (player.mediaItemCount <= 0) return@withContext null
			val index = player.currentMediaItemIndex
			if (index !in 0 until player.mediaItemCount) return@withContext null
			MediaSession.MediaItemsWithStartPosition(
				(0 until player.mediaItemCount).map(player::getMediaItemAt),
				index,
				player.currentPosition.coerceAtLeast(0L)
			)
		}

	/**
	 * Tapping an account in the Accounts tab: switch to it and resume what it played last (Android
	 * Auto opens Now Playing for it; going back shows the new account's first tab).
	 */
	private suspend fun switchAndResume(
		session: MediaLibrarySession,
		accountId: String
	): MediaSession.MediaItemsWithStartPosition {
		switchAccount(session, accountId)
		// make sure the returned queue lands on the new account's player
		withContext(Dispatchers.Main) { attachPlayer() }

		// tapping the active account keeps whatever is loaded and just plays it
		livePlayback()?.let { return it }

		val library = library()
		check(library.authenticated)
		return resume(library, restoreModes = true)
	}

	/** The last playback of [library]'s account: its book, or its saved queue. */
	private suspend fun resume(
		library: Library,
		restoreModes: Boolean
	): MediaSession.MediaItemsWithStartPosition {
		val saved = library.stateRepository.getState()

		if (library.isBook) {
			// the server keeps the exact listening position of books; the persisted playback state
			// is used as fallback when progress is unavailable (e.g. offline cold start)
			val albumId = saved.currentSong?.albumId
				?: library.albumDao.getRecentAlbums().firstOrNull()?.albumId
			return bookStart(library, requireNotNull(albumId) { "No recent playback" }, saved)
		}

		val queue = saved.queue.filter { library.allowed(it.explicitStatus) }
		if (queue.isEmpty()) {
			val songs = recentSongs(library).filter { library.allowed(it) }
			require(songs.isNotEmpty()) { "No recent playback" }
			return MediaSession.MediaItemsWithStartPosition(
				songs.map { it.toMediaItem() },
				0,
				0L
			)
		}

		val index = saved.resolveResumeIndex(queue)
		val position = saved.resolveResumePositionMs(queue, index)

		val queueIds = queue.map { it.id }
		if (restoreModes) {
			withContext(Dispatchers.Main) {
				pendingResumeListener?.let { (prevPlayer, prevListener) ->
					prevPlayer.removeListener(prevListener)
					pendingResumeListener = null
				}
				val player = holder()?.takeIf { it.isPlayerReady }?.player ?: return@withContext
				val listener = object : Player.Listener {
					override fun onTimelineChanged(timeline: Timeline, reason: Int) {
						player.removeListener(this)
						if (pendingResumeListener?.second === this) {
							pendingResumeListener = null
						}
						val ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
						if (ids != queueIds) return

						val order = saved.shuffleOrder
						if (queue == saved.queue && order.size == queue.size &&
							order.toSet().size == queue.size && order.all { it in queue.indices }
						) {
							player.shuffleOrder = BetterShuffleOrder(order.toIntArray())
						}
						player.shuffleModeEnabled = saved.isShuffleEnabled
						player.repeatMode = saved.repeatMode
						player.playbackParameters = PlaybackParameters(
							saved.playbackSpeed,
							if (saved.preservePitch) 1f else saved.playbackSpeed
						)
					}
				}
				pendingResumeListener = player to listener
				// Media3 installs the returned queue after this callback completes
				player.addListener(listener)
			}
		}

		return MediaSession.MediaItemsWithStartPosition(
			queue.map { it.toMediaItem() },
			index,
			position
		)
	}

	/** A whole book, resumed from the server side listening position unless it is finished. */
	private suspend fun bookStart(
		library: Library,
		albumId: String,
		saved: PlayerUiState? = null
	): MediaSession.MediaItemsWithStartPosition {
		val tracks = albumSongs(library, albumId)
		require(tracks.isNotEmpty()) { "Book has no audio" }

		var index = 0
		var positionMs = 0L
		val progress = library.progressRepository.getProgress(albumId)
		if (progress != null && !progress.isFinished && progress.currentTime.isPositive()) {
			mapBookPositionToTrack(tracks.map { it.duration }, progress.currentTime)?.let {
				index = it.trackIndex
				positionMs = it.offsetInTrack.inWholeMilliseconds
			}
		} else if (progress == null && saved != null && saved.currentSong?.albumId == albumId) {
			val savedQueueIndex = saved.resolveResumeIndex(saved.queue)
			val savedSongId = saved.queue.getOrNull(savedQueueIndex)?.id ?: saved.currentSong.id
			val trackIndex = tracks.indexOfFirst { it.id == savedSongId }
			if (trackIndex >= 0) {
				index = trackIndex
				positionMs = saved.resolveResumePositionMs(saved.queue, savedQueueIndex)
			}
		}

		return MediaSession.MediaItemsWithStartPosition(
			tracks.map { it.toMediaItem() },
			index,
			positionMs
		)
	}

	private suspend fun findBook(library: Library, query: String): String? {
		val trimmed = query.trim()
		if (trimmed.isEmpty()) {
			return library.albumDao.getRecentAlbums().firstOrNull()?.albumId
		}
		return library.albumDao.searchAlbumsPage(trimmed, 1, 0).firstOrNull()?.albumId
	}

	private suspend fun resolve(library: Library, item: MediaItem): List<MediaItem> {
		val id = CarMediaIds.parse(item.mediaId)
		return when {
			id?.type == CarMediaIds.RADIO -> listOfNotNull(
				library.radioDao.getRadioById(id.id)?.let(::radioPlaybackItem)
			)

			id != null && id.isBook(library) ->
				albumSongs(library, id.id).map { it.toMediaItem() }

			else -> resolveSongs(library, item).filter { library.allowed(it) }.map { it.toMediaItem() }
		}
	}

	private suspend fun resolveSongs(library: Library, item: MediaItem): List<DomainSong> {
		item.requestMetadata.searchQuery?.let { query ->
			if (query.isBlank()) return recentSongs(library)
			if (library.isBook) return findBook(library, query)?.let { albumSongs(library, it) }.orEmpty()

			val results = library.searchRepository.search(query.trim())
			val songs = results.filterIsInstance<DomainSong>().filter { library.allowed(it) }
			if (songs.isNotEmpty()) return songs
			results.filterIsInstance<DomainAlbum>().firstOrNull()?.let {
				return albumSongs(library, it.id)
			}
			results.filterIsInstance<DomainArtist>().firstOrNull()?.let {
				return artistSongs(library, it.id)
			}
			return emptyList()
		}

		val id = CarMediaIds.parse(item.mediaId)
		return when (id?.type) {
			CarMediaIds.ALBUM, CarMediaIds.BOOK -> albumSongs(library, id.id)
			CarMediaIds.ARTIST -> artistSongs(library, id.id)
			CarMediaIds.PLAYLIST -> playlistSongs(library, id.id)
			else -> listOfNotNull(
				library.songDao.getSongById(id?.id ?: item.mediaId)?.toDomainModel()
			)
		}
	}

	private suspend fun albumSongs(library: Library, albumId: String): List<DomainSong> {
		val local = library.songDao.getSongsByAlbumId(albumId).map { it.toDomainModel() }
		val songs = local.ifEmpty {
			runCatching {
				library.collectionRepository.getCollection(fullRefresh = true, collectionId = albumId).songs
			}.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
		}
		return songs.sortedWith(compareBy({ it.discNumber ?: 0 }, { it.trackNumber ?: 0 }))
	}

	private suspend fun playlistSongs(library: Library, playlistId: String): List<DomainSong> {
		val local = library.playlistDao.getPlaylistSongs(playlistId, ALL, 0).map { it.toDomainModel() }
		return local.ifEmpty {
			runCatching {
				library.collectionRepository.getCollection(fullRefresh = true, collectionId = playlistId).songs
			}.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
		}
	}

	private suspend fun artistSongs(library: Library, artistId: String): List<DomainSong> {
		val local = library.songDao.getSongsByArtistId(artistId).map { it.toDomainModel() }
		if (local.isNotEmpty()) return local
		return library.albumDao.getAlbumsByArtistId(artistId, ALL, 0)
			.flatMap { albumSongs(library, it.albumId) }
	}

	private suspend fun recentSongs(library: Library): List<DomainSong> =
		library.albumDao.getRecentAlbums().firstOrNull()
			?.let { albumSongs(library, it.albumId) }
			.orEmpty()

	private fun MediaSession.ControllerInfo.isOwnApp() = uid == Process.myUid()

	/** Books are albums of an Audiobookshelf account; they play as a whole, resumed. */
	private fun CarMediaIds.Item.isBook(library: Library) =
		type == CarMediaIds.BOOK || (type == CarMediaIds.ALBUM && library.isBook)

	private fun Library.allowed(song: DomainSong) = allowed(song.explicitStatus)

	private fun Library.allowed(status: DomainExplicitStatus) =
		status != DomainExplicitStatus.Explicit ||
			preferenceManager.explicitContentPlayback == ExplicitContentPlayback.Allowed

	// endregion

	// region items

	private enum class Style(val value: Int) {
		List(MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM),
		Grid(MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM);

		/** How the children of a node are laid out, both browsable and playable. */
		fun extras() = Bundle().apply {
			putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, value)
			putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, value)
		}
	}

	/** Tabs and fixed folders. Titles and layout follow the account type (music or books). */
	private fun catalogFolder(
		id: String,
		library: Library,
		childStyle: Style? = null
	): MediaItem? {
		val books = runCatching { library.isBook }.getOrDefault(false)
		val tabId = CarMediaIds.tab(id, library.account.accountId)
		return when (id) {
			CarMediaIds.ROOT -> folder(id, context.getString(R.string.app_name))
			CarMediaIds.RECENT -> folder(
				tabId,
				context.getString(if (books) R.string.audiobook_continue else R.string.car_recent),
				R.drawable.ic_car_recent,
				childStyle = childStyle ?: if (books) Style.Grid else null
			)

			CarMediaIds.ALBUMS -> folder(
				tabId,
				context.getString(if (books) R.string.title_books else R.string.title_albums),
				if (books) R.drawable.ic_car_books else R.drawable.ic_car_albums,
				childStyle = childStyle ?: if (books) Style.Grid else null
			)

			CarMediaIds.ARTISTS -> folder(
				tabId,
				context.getString(if (books) R.string.title_authors else R.string.title_artists),
				R.drawable.ic_car_artists,
				childStyle = Style.List
			)

			CarMediaIds.ACCOUNTS -> folder(
				tabId,
				accountsTabTitle(library),
				R.drawable.ic_car_accounts,
				childStyle = Style.Grid
			)

			CarMediaIds.PLAYLISTS -> folder(
				id,
				context.getString(R.string.title_playlists),
				R.drawable.ic_car_playlists,
				childStyle = Style.List
			)

			CarMediaIds.RADIOS -> folder(
				id,
				context.getString(R.string.title_radios),
				R.drawable.ic_car_radio,
				childStyle = Style.List
			)

			CarMediaIds.SERIES -> folder(
				id,
				context.getString(R.string.title_series),
				R.drawable.ic_car_series,
				childStyle = Style.List
			)

			else -> null
		}
	}

	/**
	 * Android Auto remembers the selected tab by its title (not its id or position). The Accounts
	 * tab gets an invisible, per account suffix, so after a switch the remembered "Accounts" no
	 * longer exists and Auto selects the first tab (Recent / Continue) of the new account.
	 */
	private fun accountsTabTitle(library: Library): String {
		val index = accountStore.accounts.indexOfFirst { it.id == library.account.accountId }
		return context.getString(R.string.car_accounts) + ZERO_WIDTH_SPACE.repeat(index + 1)
	}

	private fun resourceUri(resource: Int) =
		"android.resource://${context.packageName}/$resource".toUri()

	private fun folder(
		id: String,
		title: String,
		icon: Int? = null,
		artworkUri: android.net.Uri? = null,
		mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
		childStyle: Style? = null
	) = MediaItem.Builder()
		.setMediaId(id)
		.setMediaMetadata(
			MediaMetadata.Builder()
				.setTitle(title)
				.setIsBrowsable(true)
				.setIsPlayable(false)
				.setMediaType(mediaType)
				.setExtras(childStyle?.extras())
				.setArtworkUri(artworkUri ?: icon?.let(::resourceUri))
				.build()
		)
		.build()

	private fun albumItem(album: AlbumEntity) =
		albumItem(album.albumId, album.name, album.artistName, album.coverArtId)

	private fun albumItem(album: DomainAlbum) =
		albumItem(album.id, album.name, album.artistName, album.coverArtId)

	private fun albumItem(id: String, name: String?, artist: String?, coverArtId: String?) =
		MediaItem.Builder()
			.setMediaId(CarMediaIds.item(CarMediaIds.ALBUM, id))
			.setMediaMetadata(
				MediaMetadata.Builder()
					.setTitle(name ?: context.getString(R.string.info_unknown))
					.setSubtitle(artist)
					.setArtist(artist)
					.setIsBrowsable(true)
					.setIsPlayable(false)
					.setMediaType(MediaMetadata.MEDIA_TYPE_ALBUM)
					.setArtworkUri(coverArtId?.buildCoverUri())
					.build()
			)
			.build()

	private fun artistItem(artist: ArtistEntity) = artistItem(artist, Style.List)

	private fun artistItem(artist: ArtistEntity, childStyle: Style) = folder(
		id = CarMediaIds.item(CarMediaIds.ARTIST, artist.artistId),
		title = artist.name,
		artworkUri = artist.coverArtId?.buildCoverUri(),
		mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
		childStyle = childStyle
	)

	private fun artistItem(artist: DomainArtist) = folder(
		id = CarMediaIds.item(CarMediaIds.ARTIST, artist.id),
		title = artist.name,
		artworkUri = artist.coverArtId?.buildCoverUri(),
		mediaType = MediaMetadata.MEDIA_TYPE_ARTIST,
		childStyle = Style.List
	)

	private fun playlistItem(playlist: PlaylistEntity) =
		playlistItem(playlist.playlistId, playlist.name, playlist.owner, playlist.coverArtId)

	private fun playlistItem(playlist: DomainPlaylist) =
		playlistItem(playlist.id, playlist.name, playlist.owner, playlist.coverArtId)

	private fun playlistItem(id: String, name: String?, owner: String?, coverArtId: String?) =
		MediaItem.Builder()
			.setMediaId(CarMediaIds.item(CarMediaIds.PLAYLIST, id))
			.setMediaMetadata(
				MediaMetadata.Builder()
					.setTitle(name ?: context.getString(R.string.car_unnamed_playlist))
					.setSubtitle(owner)
					.setIsBrowsable(true)
					.setIsPlayable(false)
					.setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
					.setExtras(Style.List.extras())
					.setArtworkUri(coverArtId?.buildCoverUri())
					.build()
			)
			.build()

	private fun radioItem(radio: RadioEntity) = MediaItem.Builder()
		.setMediaId(CarMediaIds.item(CarMediaIds.RADIO, radio.radioId))
		.setMediaMetadata(radioMetadata(radio))
		.build()

	private fun radioMetadata(radio: RadioEntity) = MediaMetadata.Builder()
		.setTitle(radio.name)
		.setSubtitle(context.getString(R.string.car_live_radio))
		.setArtist(context.getString(R.string.car_live_radio))
		.setIsBrowsable(false)
		.setIsPlayable(true)
		.setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
		.setArtworkUri(radio.coverArtId?.buildCoverUri() ?: resourceUri(R.drawable.ic_car_radio))
		.build()

	/** Same shape as the phone's radio playback: the stream URL, played as a live item. */
	private fun radioPlaybackItem(radio: RadioEntity) = MediaItem.Builder()
		.setUri(radio.streamUrl)
		.setMediaId("radio_${radio.name.hashCode()}")
		.setMediaMetadata(radioMetadata(radio))
		.setLiveConfiguration(MediaItem.LiveConfiguration.Builder().build())
		.build()

	private fun songItem(
		song: DomainSong,
		albumId: String? = null,
		playlistId: String? = null,
		position: Int? = null
	): MediaItem {
		val playback = song.toMediaItem()
		return MediaItem.Builder()
			.setMediaId(CarMediaIds.item(CarMediaIds.SONG, song.id, albumId, playlistId, position))
			.setMediaMetadata(playback.mediaMetadata)
			.build()
	}

	/** Book items with their listening progress, for albums of an Audiobookshelf account. */
	private suspend fun books(library: Library, albums: List<AlbumEntity>): List<MediaItem> {
		if (albums.isEmpty()) return emptyList()
		val progress = if (albums.size == 1) {
			val albumId = albums[0].albumId
			library.audiobookDao.getProgress(albumId)?.let { mapOf(albumId to it) }.orEmpty()
		} else {
			albums.map { it.albumId }
				.chunked(500)
				.flatMap { library.audiobookDao.getProgressByAlbumIds(it) }
				.associateBy { it.albumId }
		}
		return albums.map { album ->
			val entry = progress[album.albumId]
			bookItem(
				id = album.albumId,
				title = album.name,
				author = album.artistName,
				coverArtId = album.coverArtId,
				fraction = entry?.progress,
				finished = entry?.isFinished == true
			)
		}
	}

	private fun bookItems(books: List<DomainBook>): List<MediaItem> =
		books.map { book ->
			bookItem(
				id = book.id,
				title = book.title,
				author = book.authors.joinToString { it.name }.ifBlank { null },
				coverArtId = book.coverArtId,
				fraction = book.progress?.progress,
				finished = book.isFinished
			)
		}

	private fun bookItem(
		id: String,
		title: String?,
		author: String?,
		coverArtId: String?,
		fraction: Float?,
		finished: Boolean
	) = MediaItem.Builder()
		.setMediaId(CarMediaIds.item(CarMediaIds.BOOK, id))
		.setMediaMetadata(
			MediaMetadata.Builder()
				.setTitle(title ?: context.getString(R.string.info_unknown))
				.setSubtitle(author)
				.setArtist(author)
				.setIsBrowsable(false)
				.setIsPlayable(true)
				.setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK)
				.setArtworkUri(coverArtId?.buildCoverUri())
				.setExtras(Bundle().apply {
					when {
						finished -> putInt(
							MediaConstants.EXTRAS_KEY_COMPLETION_STATUS,
							MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_FULLY_PLAYED
						)

						fraction != null && fraction > 0f -> {
							putInt(
								MediaConstants.EXTRAS_KEY_COMPLETION_STATUS,
								MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_PARTIALLY_PLAYED
							)
							putDouble(
								MediaConstants.EXTRAS_KEY_COMPLETION_PERCENTAGE,
								fraction.coerceIn(0f, 1f).toDouble()
							)
						}

						else -> putInt(
							MediaConstants.EXTRAS_KEY_COMPLETION_STATUS,
							MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_NOT_PLAYED
						)
					}
				})
				.build()
		)
		.build()

	/** A complete, title sorted list, so the host can offer its A to Z index. */
	private suspend fun alphabetical(items: List<MediaItem>): List<MediaItem> =
		withContext(Dispatchers.Default) {
			val collator = Collator.getInstance(context.resources.configuration.locales[0])
			items.sortedWith { a, b ->
				collator.compare(a.mediaMetadata.title.toString(), b.mediaMetadata.title.toString())
					.takeIf { it != 0 } ?: a.mediaId.compareTo(b.mediaId)
			}
		}

	// endregion

	// region change notifications

	/**
	 * Tells subscribed browsers when the active account's library changes, and refreshes every
	 * account dependent node after a switch. Runs until the returned job is cancelled.
	 */
	@OptIn(ExperimentalCoroutinesApi::class)
	fun observe(session: MediaLibrarySession): Job = scope.launch {
		var previous: AccountSession? = null
		accountSessions.current.collectLatest { account ->
			previous?.takeIf { it !== account }?.let { notifyAccountChanged(session, it.accountId) }
			previous = account

			val library = Library(account)
			fun changed(base: String, count: Int = ALL) =
				session.notifyChildrenChanged(CarMediaIds.tab(base, account.accountId), count, null)

			runCatching {
				coroutineScope {
					watch(library.albumDao.observeRecentAlbumIds()) { changed(CarMediaIds.RECENT, it.size) }
					watch(library.albumDao.observeAlbumCount()) { changed(CarMediaIds.ALBUMS) }
					watch(library.artistDao.observeArtistCount()) { changed(CarMediaIds.ARTISTS, it) }
					val ownerAndCount = library.playlistVisibility.ownerChanges.flatMapLatest { owner ->
						library.playlistDao.observePlaylistCount(owner).map { owner to it }
					}
					watch(ownerAndCount) { (_, count) ->
						session.notifyChildrenChanged(CarMediaIds.PLAYLISTS, count, null)
					}
					watch(library.radioDao.observeRadioCount()) {
						session.notifyChildrenChanged(CarMediaIds.RADIOS, it, null)
					}
					if (library.isBook) {
						watch(library.audiobookDao.observeAllProgress()) {
							changed(CarMediaIds.RECENT)
							changed(CarMediaIds.ALBUMS)
						}
					}
				}
			}.onFailure {
				if (it is CancellationException) throw it
				Logger.w(TAG, "Stopped observing the library of ${account.accountId}", it)
			}
		}
	}

	private fun <T> CoroutineScope.watch(flow: Flow<T>, onChange: (T) -> Unit) = launch {
		flow.distinctUntilChanged().drop(1).collect { onChange(it) }
	}

	// endregion

	private fun <T : Any> libraryFuture(
		requiresAuth: Boolean = true,
		block: suspend (Library) -> LibraryResult<T>
	): ListenableFuture<LibraryResult<T>> = future {
		val library = library()
		if (requiresAuth && !library.authenticated) {
			signInError()
		} else try {
			block(library)
		} catch (e: CancellationException) {
			throw e
		} catch (_: IllegalArgumentException) {
			LibraryResult.ofError<T>(SessionError.ERROR_BAD_VALUE)
		} catch (e: Exception) {
			Logger.e(TAG, "Unable to load library", e)
			LibraryResult.ofError<T>(
				SessionError(SessionError.ERROR_IO, context.getString(R.string.car_load_error))
			)
		}
	}

	private fun <T : Any> signInError() = LibraryResult.ofError<T>(
		SessionError(
			SessionError.ERROR_SESSION_AUTHENTICATION_EXPIRED,
			context.getString(R.string.car_sign_in)
		)
	)

	private fun <T> future(block: suspend () -> T): ListenableFuture<T> {
		val result = SettableFuture.create<T>()
		val job = scope.launch(Dispatchers.IO) {
			try {
				result.set(withTimeout(20_000) { block() })
			} catch (e: CancellationException) {
				result.cancel(false)
			} catch (e: Exception) {
				Logger.w(TAG, "Media request failed", e)
				result.setException(e)
			}
		}
		job.invokeOnCompletion { if (!result.isDone) result.cancel(false) }
		result.addListener({ if (result.isCancelled) job.cancel() }, MoreExecutors.directExecutor())
		return result
	}
}
