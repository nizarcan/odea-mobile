/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.parser

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import io.github.nizarcan.odea.domain.model.lyrics.LyricsLine
import io.github.nizarcan.odea.domain.model.lyrics.LyricsWord
import io.github.nizarcan.odea.util.Logger
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@Serializable
private data class YoulyResponse(
	val lyrics: List<YoulyLine> = emptyList()
)

@Serializable
private data class YoulyLine(
	val time: Long = 0L,
	val text: String = "",
	val syllabus: List<YoulySyllable>? = null
)

@Serializable
private data class YoulySyllable(
	val time: Long = 0L,
	val duration: Long = 0L,
	val text: String = ""
)

object LyricsContentParser {
	private val jsonParser = Json {
		isLenient = true
		explicitNulls = false
		ignoreUnknownKeys = true
	}

	fun parse(content: String): List<LyricsLine>? {
		val text = content.trim()
		if (text.isEmpty()) return null

		return try {
			if (text.startsWith("{")) {
				parseJson(text)
			} else {
				parseLrc(text)
			}
		} catch (e: Exception) {
			Logger.e("LyricRepository", "Lyrics parsing failed!", e)
			null
		}
	}

	private fun parseJson(jsonString: String): List<LyricsLine>? {
		val jsonObject = jsonParser.parseToJsonElement(jsonString).jsonObject

		val syncedStr = jsonObject["syncedLyrics"]?.jsonPrimitive?.contentOrNull
		if (!syncedStr.isNullOrEmpty()) {
			return parseLrc(syncedStr)
		}

		val plainStr = jsonObject["plainLyrics"]?.jsonPrimitive?.contentOrNull
		if (!plainStr.isNullOrEmpty()) {
			return plainStr.lineSequence()
				.map { LyricsLine(text = it.trim()) }
				.toList()
		}

		if (jsonObject.containsKey("lyrics")) {
			val youlyResponse = jsonParser.decodeFromJsonElement<YoulyResponse>(jsonObject)
			return parseYoulyResponse(youlyResponse)
		}

		return null
	}

	private fun parseYoulyResponse(response: YoulyResponse): List<LyricsLine>? {
		if (response.lyrics.isEmpty()) return null
		return response.lyrics.map { line ->
			LyricsLine(
				time = line.time.milliseconds,
				text = line.text,
				words = line.syllabus?.map { syl ->
					LyricsWord(syl.time.milliseconds, syl.duration.milliseconds, syl.text)
				}
			)
		}.sortedBy { it.time }
	}

	private fun parseLrc(input: String): List<LyricsLine> {
		if (!input.contains('[')) {
			return input.lineSequence().map { LyricsLine(text = it.trim()) }.toList()
		}

		val result = mutableListOf<LyricsLine>()
		for (line in input.lineSequence()) {
			if (line.isBlank()) continue
			val parsed = try {
				if (line.startsWith('[')) {
					val close = line.indexOf(']')
					if (close > 0) {
						val timestamp = line.substring(1, close)
						val text = line.substring(close + 1).trim()
						val colon = timestamp.indexOf(':')
						if (colon <= 0 || timestamp.any { it.isLetter() }) {
							if (text.isNotEmpty()) LyricsLine(text = text) else null
						} else {
							val dot = timestamp.indexOf('.', startIndex = colon + 1)
							val minutes = timestamp.substring(0, colon).toLong()
							val seconds = if (dot > 0) {
								timestamp.substring(colon + 1, dot).toLong()
							} else {
								timestamp.substring(colon + 1).toLong()
							}
							val hundredths = if (dot > 0) {
								timestamp.substring(dot + 1).toLong()
							} else 0L
							val duration =
								minutes.minutes + seconds.seconds + (hundredths * 10).milliseconds
							LyricsLine(time = duration, text = text)
						}
					} else {
						LyricsLine(text = line.trim())
					}
				} else {
					LyricsLine(text = line.trim())
				}
			} catch (_: Exception) {
				null
			}
			if (parsed != null) result.add(parsed)
		}
		result.sortBy { it.time }
		return result
	}
}
