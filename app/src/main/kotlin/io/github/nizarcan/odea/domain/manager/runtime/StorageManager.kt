/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.manager.runtime

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.jvm.javaio.copyTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.nizarcan.odea.domain.accounts.AccountFiles
import io.github.nizarcan.odea.domain.accounts.AccountSession
import io.github.nizarcan.odea.domain.model.settings.DownloadStorage
import io.github.nizarcan.odea.preferences.PreferenceManager
import io.github.nizarcan.odea.util.xxHash32
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class StorageManager(
	private val context: Context,
	private val preferenceManager: PreferenceManager,
	accountSession: AccountSession
) {
	private data class HashResult(
		val parentDirectory: Pair<String, String>,
		val fileName: String
	)

	private val dispatcher = Dispatchers.IO

	private val accountId = accountSession.accountId.orEmpty()

	private fun internalDownloadDir(): File =
		File(context.filesDir, AccountFiles.downloadsDirName(accountId))

	private fun coverArtDir(): File =
		File(context.filesDir, AccountFiles.coversDirName(accountId))

	private fun coverArtPath(coverArtId: String): File {
		val hash = coverArtId.xxHash32() + ("$coverArtId|cover").xxHash32() // Yeh
		return File(
			File(
				coverArtDir(), hash.take(2)
			), hash.drop(2)
		)
	}

	fun getCoverArtFile(coverArtId: String): File? =
		coverArtPath(coverArtId).takeIf { it.isFile && it.length() > 0 }

	fun saveCoverArt(coverArtId: String, bytes: ByteArray): Boolean {
		if (bytes.isEmpty()) return false

		val file = coverArtPath(coverArtId)
		val directory = file.parentFile ?: return false
		directory.mkdirs()

		return try {
			val temp = File.createTempFile(file.name, ".part", directory)
			temp.writeBytes(bytes)
			if (file.exists()) file.delete()
			val renamed = temp.renameTo(file)
			if (!renamed) temp.delete()
			renamed
		} catch (_: Exception) {
			false
		}
	}

	fun deleteCoverArt(coverArtId: String) {
		coverArtPath(coverArtId).delete()
	}

	fun clearCoverArts() {
		coverArtDir().deleteRecursively()
	}

	private fun externalDownloadDirs(): List<File> =
		context.getExternalFilesDirs(null)
			.filterNotNull()
			.filter { dir ->
				runCatching {
					val volume = context
						.getSystemService(StorageManager::class.java)
						?.getStorageVolume(dir)

					volume?.isRemovable == true &&
						Environment.getExternalStorageState(dir) == Environment.MEDIA_MOUNTED
				}.getOrDefault(false)
			}
			.map { File(it, AccountFiles.downloadsDirName(accountId)) }

	fun externalDownloadDir(): File? = externalDownloadDirs().firstOrNull()

	fun isExternalStorageAvailable(): Boolean = externalDownloadDir() != null

	fun getDownloadDirFor(storage: DownloadStorage): File? = when (storage) {
		DownloadStorage.Internal -> internalDownloadDir().apply { mkdirs() }
		DownloadStorage.External -> externalDownloadDir()?.apply { mkdirs() }
	}

	fun currentDownloadDir(): File =
		getDownloadDirFor(preferenceManager.downloadStorage)
			?: internalDownloadDir().apply { mkdirs() }

	fun allDownloadDirs(): List<File> =
		(listOf(internalDownloadDir()) + externalDownloadDirs())
			.distinctBy { it.absolutePath }

	private fun generatePathHash(albumId: String, songId: String): HashResult {
		val template = "$albumId-$songId".takeIf { it.length > 4 }
			?: UUID.randomUUID().toString()
		val hash = template.xxHash32()

		return HashResult(
			parentDirectory = Pair(
				hash.substring(0, 2),
				hash.substring(2, 4)
			),
			fileName = hash.substring(4)
		)
	}

	fun getDownloadPath(
		songId: String,
		albumId: String? = null,
		extension: String = "bin"
	): String {
		val downloadsDir = currentDownloadDir()
		return generatePathHash(albumId ?: songId, songId)
			.let { hashResult ->
				val dir = File(
					File(downloadsDir, hashResult.parentDirectory.first),
					hashResult.parentDirectory.second
				).apply { mkdirs() }

				File(dir, "${hashResult.fileName}.$extension").absolutePath
			}
	}

	fun getTempDownloadPath(path: String): String = "$path.part"

	fun commitFile(tempPath: String, finalPath: String): Boolean {
		val tempFile = File(tempPath)
		val finalFile = File(finalPath)
		if (!tempFile.exists()) return false

		if (finalFile.exists()) finalFile.delete()

		return tempFile.renameTo(finalFile)
	}

	fun moveFile(sourcePath: String, targetPath: String): Boolean {
		val source = File(sourcePath)
		if (!source.exists()) return false

		val target = File(targetPath)
		target.parentFile?.mkdirs()

		if (target.exists()) target.delete()

		if (source.renameTo(target)) return true

		val temp = File("$targetPath.part")
		return try {
			source.inputStream().use { input ->
				BufferedOutputStream(temp.outputStream(), MOVE_BUFFER_BYTES).use { output ->
					input.copyTo(output, bufferSize = MOVE_BUFFER_BYTES)
				}
			}

			if (target.exists()) target.delete()

			if (temp.renameTo(target)) {
				source.delete()
				true
			} else {
				temp.delete()
				false
			}
		} catch (_: Exception) {
			temp.delete()
			false
		}
	}

	fun deleteFile(path: String): Boolean {
		return File(path).delete()
	}

	fun deleteTempFile(path: String): Boolean {
		return deleteFile(getTempDownloadPath(path))
	}

	fun deleteSongFiles(songId: String, albumId: String? = null) {
		val hash = generatePathHash(albumId ?: songId, songId)
		val prefix = "${hash.fileName}."
		allDownloadDirs().forEach { baseDir ->
			val targetDir = File(
				File(baseDir, hash.parentDirectory.first),
				hash.parentDirectory.second
			)
			if (!targetDir.isDirectory) return@forEach

			targetDir.listFiles()
				?.filter { it.isFile && it.name.startsWith(prefix) }
				?.forEach { it.delete() }
		}
	}

	fun clearTempDownloads() {
		allDownloadDirs().forEach { dir ->
			if (!dir.exists()) return@forEach

			dir.walkTopDown()
				.filter { it.isFile && it.name.endsWith(".part") }
				.toList()
				.forEach { it.delete() }
		}
	}

	fun getFileSize(path: String): Long {
		return try {
			File(path).length()
		} catch (_: Exception) {
			0L
		}
	}

	suspend fun saveFile(path: String, channel: ByteReadChannel) {
		withContext(dispatcher) {
			BufferedOutputStream(FileOutputStream(path), SAVE_BUFFER_BYTES).use { outputStream ->
				channel.copyTo(outputStream)
			}
		}
	}

	/** Deletes all local data of an account that is being removed. */
	fun deleteAccountStorage(accountId: String) {
		val downloadDirs = buildList {
			add(File(context.filesDir, AccountFiles.downloadsDirName(accountId)))
			context.getExternalFilesDirs(null)
				.filterNotNull()
				.forEach { add(File(it, AccountFiles.downloadsDirName(accountId))) }
		}

		downloadDirs.forEach { dir -> if (dir.exists()) dir.deleteRecursively() }
		File(context.filesDir, AccountFiles.coversDirName(accountId)).deleteRecursively()
	}

	fun clearDownloads() {
		allDownloadDirs().forEach { dir ->
			if (dir.exists()) {
				dir.listFiles()?.forEach { it.deleteRecursively() }
			}
		}
	}

	fun getCurrentFreeSpace(): Long {
		val fileStats = StatFs(currentDownloadDir().absolutePath)
		return fileStats.freeBytes
	}

	private companion object {
		const val SAVE_BUFFER_BYTES = 64 * 1024
		const val MOVE_BUFFER_BYTES = 256 * 1024
	}
}
