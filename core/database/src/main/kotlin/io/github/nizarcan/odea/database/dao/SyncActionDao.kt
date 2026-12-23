/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import io.github.nizarcan.odea.database.entity.SyncActionEntity

@Dao
interface SyncActionDao {
	@Insert
	suspend fun enqueue(action: SyncActionEntity)

	@Transaction
	@Query("SELECT * FROM SyncActionEntity ORDER BY id ASC")
	suspend fun getPendingActions(): List<SyncActionEntity>

	@Query("DELETE FROM SyncActionEntity WHERE id = :id")
	suspend fun removeAction(id: Int)

	@Query("UPDATE SyncActionEntity SET itemId = :newItemId WHERE itemId = :oldItemId")
	suspend fun updateItemId(oldItemId: String, newItemId: String)

	@Query("DELETE FROM SyncActionEntity WHERE actionType = 'PROGRESS' AND itemId = :itemId")
	suspend fun removeProgressActions(itemId: String)

	@Query("DELETE FROM SyncActionEntity")
	suspend fun clearAllActions()
}
