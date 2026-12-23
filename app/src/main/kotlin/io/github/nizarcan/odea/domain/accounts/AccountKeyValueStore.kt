/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.accounts

import com.russhwolf.settings.Settings

/**
 * Small typed key/value surface over the app settings so the account store and the legacy
 * migration can be unit tested without Android or SharedPreferences.
 */
interface AccountKeyValueStore {
	fun string(key: String, defaultValue: String = ""): String
	fun putString(key: String, value: String)
	fun long(key: String, defaultValue: Long = 0L): Long
	fun putLong(key: String, value: Long)
	fun boolean(key: String, defaultValue: Boolean = false): Boolean
	fun putBoolean(key: String, value: Boolean)
	fun remove(key: String)
	fun keys(): Set<String>
}

class SettingsAccountKeyValueStore(
	private val settings: Settings
) : AccountKeyValueStore {
	override fun string(key: String, defaultValue: String): String =
		settings.getString(key, defaultValue)

	override fun putString(key: String, value: String) {
		settings.putString(key, value)
	}

	override fun long(key: String, defaultValue: Long): Long =
		settings.getLong(key, defaultValue)

	override fun putLong(key: String, value: Long) {
		settings.putLong(key, value)
	}

	override fun boolean(key: String, defaultValue: Boolean): Boolean =
		settings.getBoolean(key, defaultValue)

	override fun putBoolean(key: String, value: Boolean) {
		settings.putBoolean(key, value)
	}

	override fun remove(key: String) {
		settings.remove(key)
	}

	override fun keys(): Set<String> = settings.keys
}
