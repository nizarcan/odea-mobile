/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import io.github.nizarcan.odea.util.Logger
import java.io.File

/**
 * Moves the single account's on device data into the first account's namespaced locations. Runs
 * before Koin and before Room opens the database.
 */
object AndroidAccountMigration {
	private const val TAG = "AccountMigration"
	private const val DOWNLOAD_TABLE = "DownloadEntity"

	fun migrate(context: Context, accountId: String, accountIds: Set<String> = setOf(accountId)) {
		val downloadMoves = moveDownloads(context, accountId, accountIds)
		moveCovers(context, accountId, accountIds)
		renameDatabase(context, accountId, downloadMoves)
	}

	private fun renameDatabase(
		context: Context,
		accountId: String,
		downloadMoves: List<Pair<File, File>>
	) {
		val oldFile = context.getDatabasePath(AccountFiles.LEGACY_DATABASE_NAME)
		if (!oldFile.exists()) return

		val newFile = context.getDatabasePath(AccountFiles.databaseName(accountId))
		newFile.parentFile?.mkdirs()

		val moved = oldFile.renameTo(newFile)
		if (!moved) {
			Logger.e(TAG, "Could not rename ${oldFile.name} to ${newFile.name}")
			return
		}

		for (suffix in listOf("-wal", "-shm", "-journal")) {
			val oldSidecar = File(oldFile.parentFile, oldFile.name + suffix)
			if (!oldSidecar.exists()) continue
			oldSidecar.renameTo(File(newFile.parentFile, newFile.name + suffix))
		}

		// Room's empty lock file is not part of the database and can just go away
		File(oldFile.parentFile, oldFile.name + ".lck").delete()

		if (downloadMoves.isEmpty()) return

		runCatching {
			SQLiteDatabase.openDatabase(
				newFile.absolutePath,
				null,
				SQLiteDatabase.OPEN_READWRITE
			).use { database ->
				downloadMoves.forEach { (oldDir, newDir) ->
					val oldPrefix = oldDir.absolutePath + "/"
					val newPrefix = newDir.absolutePath + "/"
					database.execSQL(
						"UPDATE $DOWNLOAD_TABLE SET filePath = ? || substr(filePath, ?) " +
							"WHERE filePath LIKE ? || '%'",
						arrayOf<Any>(newPrefix, oldPrefix.length + 1, oldPrefix)
					)
				}
			}
		}.onFailure {
			Logger.e(TAG, "Could not rewrite download paths after moving them", it)
		}
	}

	private fun moveDownloads(
		context: Context,
		accountId: String,
		accountIds: Set<String>
	): List<Pair<File, File>> {
		val moves = mutableListOf<Pair<File, File>>()

		val bases = buildList {
			add(File(context.filesDir, AccountFiles.LEGACY_DOWNLOADS_DIR))
			context.getExternalFilesDirs(null)
				.filterNotNull()
				.forEach { add(File(it, AccountFiles.LEGACY_DOWNLOADS_DIR)) }
		}.distinctBy { it.absolutePath }

		for (base in bases) {
			if (!base.isDirectory) continue

			val target = File(base, accountId)
			val entries = base.listFiles()
				?.filter { it.absolutePath != target.absolutePath && it.name !in accountIds }
				?: emptyList()
			if (entries.isEmpty()) continue

			target.mkdirs()
			entries.forEach { entry ->
				val destination = File(target, entry.name)
				if (destination.exists()) destination.deleteRecursively()
				if (!entry.renameTo(destination)) {
					Logger.e(TAG, "Could not move ${entry.absolutePath}")
				}
			}
			moves.add(base to target)
		}

		return moves
	}

	private fun moveCovers(context: Context, accountId: String, accountIds: Set<String>) {
		val base = File(context.filesDir, AccountFiles.LEGACY_COVERS_DIR)
		if (!base.isDirectory) return

		val target = File(base, accountId)
		val entries = base.listFiles()
			?.filter { it.absolutePath != target.absolutePath && it.name !in accountIds }
			?: return
		if (entries.isEmpty()) return

		target.mkdirs()
		entries.forEach { entry ->
			val destination = File(target, entry.name)
			if (destination.exists()) destination.deleteRecursively()
			if (!entry.renameTo(destination)) {
				Logger.e(TAG, "Could not move ${entry.absolutePath}")
			}
		}
	}
}
