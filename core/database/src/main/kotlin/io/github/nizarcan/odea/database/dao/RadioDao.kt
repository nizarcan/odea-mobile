/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.dao

import androidx.paging.PagingSource
import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow
import io.github.nizarcan.odea.database.entity.RadioEntity
import io.github.nizarcan.odea.util.Logger

@Dao
interface RadioDao {

	@Insert(onConflict = OnConflictStrategy.REPLACE)
	suspend fun insertRadios(radios: List<RadioEntity>)

	@Query("SELECT * FROM RadioEntity ORDER BY name ASC")
	fun getRadios(): PagingSource<Int, RadioEntity>

	@Query("SELECT * FROM RadioEntity ORDER BY name COLLATE NOCASE, radioId")
	suspend fun getAllRadios(): List<RadioEntity>

	@Query("SELECT COUNT(*) FROM RadioEntity")
	fun observeRadioCount(): Flow<Int>

	@Query("SELECT * FROM RadioEntity WHERE radioId = :radioId LIMIT 1")
	suspend fun getRadioById(radioId: String): RadioEntity?

	@Query("DELETE FROM RadioEntity WHERE radioId = :radioId")
	suspend fun deleteRadio(radioId: String)

	@Query("DELETE FROM RadioEntity WHERE radioId IN (:radioIds)")
	suspend fun deleteRadiosByIds(radioIds: List<String>)

	@Query("DELETE FROM RadioEntity")
	suspend fun clearAllRadios()

	@Query("SELECT radioId FROM RadioEntity")
	suspend fun getAllRadioIds(): List<String>

	@Transaction
	suspend fun deleteObsoleteRadios(remoteIds: Set<String>) {
		val obsolete = getAllRadioIds().filter { it !in remoteIds }
		if (obsolete.isEmpty()) return
		Logger.w("RadioDao", "deleting ${obsolete.size} obsolete radios")
		obsolete.chunked(500).forEach { deleteRadiosByIds(it) }
	}
}
