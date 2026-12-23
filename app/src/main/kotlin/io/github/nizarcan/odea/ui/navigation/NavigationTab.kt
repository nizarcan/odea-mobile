/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.navigation

import androidx.compose.ui.graphics.vector.ImageVector
import io.github.nizarcan.odea.R
import io.github.nizarcan.odea.icons.Icons
import io.github.nizarcan.odea.icons.filled.Album
import io.github.nizarcan.odea.icons.filled.Artist
import io.github.nizarcan.odea.icons.filled.Genre
import io.github.nizarcan.odea.icons.filled.LibraryMusic
import io.github.nizarcan.odea.icons.filled.Radio
import io.github.nizarcan.odea.icons.outlined.Album
import io.github.nizarcan.odea.icons.outlined.Artist
import io.github.nizarcan.odea.icons.outlined.Genre
import io.github.nizarcan.odea.icons.outlined.LibraryMusic
import io.github.nizarcan.odea.icons.outlined.Note
import io.github.nizarcan.odea.icons.outlined.PlaylistPlay
import io.github.nizarcan.odea.icons.outlined.Radio
import io.github.nizarcan.odea.icons.outlined.Search
import io.github.nizarcan.odea.icons.outlined.Statistics

enum class NavigationTab(
	val destination: Screen,
	val iconFilled: ImageVector,
	val iconOutlined: ImageVector = iconFilled,
	val label: Int
) {
	LIBRARY(
		destination = Screen.Library(),
		iconFilled = Icons.Filled.LibraryMusic,
		iconOutlined = Icons.Outlined.LibraryMusic,
		label = R.string.title_library
	),
	ALBUMS(
		destination = Screen.AlbumList(),
		iconFilled = Icons.Filled.Album,
		iconOutlined = Icons.Outlined.Album,
		label = R.string.title_albums
	),
	PLAYLISTS(
		destination = Screen.PlaylistList(),
		iconFilled = Icons.Outlined.PlaylistPlay,
		label = R.string.title_playlists
	),
	ARTISTS(
		destination = Screen.ArtistList(),
		iconFilled = Icons.Filled.Artist,
		iconOutlined = Icons.Outlined.Artist,
		label = R.string.title_artists
	),
	SEARCH(
		destination = Screen.Search(),
		iconFilled = Icons.Outlined.Search,
		iconOutlined = Icons.Outlined.Search,
		label = R.string.title_search
	),
	GENRES(
		destination = Screen.GenreList(),
		iconFilled = Icons.Filled.Genre,
		iconOutlined = Icons.Outlined.Genre,
		label = R.string.title_genres
	),
	SONGS(
		destination = Screen.SongList(),
		iconFilled = Icons.Outlined.Note,
		iconOutlined = Icons.Outlined.Note,
		label = R.string.title_songs
	),
	RADIOS(
		destination = Screen.RadioList(),
		iconFilled = Icons.Filled.Radio,
		iconOutlined = Icons.Outlined.Radio,
		label = R.string.title_radios
	),
	STATISTICS(
		destination = Screen.Statistics(),
		iconFilled = Icons.Outlined.Statistics,
		label = R.string.title_statistics
	)
}
