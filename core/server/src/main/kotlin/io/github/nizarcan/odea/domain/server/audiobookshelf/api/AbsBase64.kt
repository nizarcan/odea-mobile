/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.server.audiobookshelf.api

import java.io.ByteArrayOutputStream

/**
 * Minimal Base64 implementation so the client works identically on Android (minSdk 24, where
 * `java.util.Base64` is unavailable) and in JVM unit tests (where `android.util.Base64` is not mocked).
 */
internal object AbsBase64 {
	private const val STANDARD = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
	private const val URL_SAFE = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

	fun encode(bytes: ByteArray): String {
		val builder = StringBuilder((bytes.size + 2) / 3 * 4)
		var i = 0

		while (i + 2 < bytes.size) {
			val b0 = bytes[i].toInt() and 0xFF
			val b1 = bytes[i + 1].toInt() and 0xFF
			val b2 = bytes[i + 2].toInt() and 0xFF

			builder.append(STANDARD[b0 shr 2])
			builder.append(STANDARD[((b0 and 0x03) shl 4) or (b1 shr 4)])
			builder.append(STANDARD[((b1 and 0x0F) shl 2) or (b2 shr 6)])
			builder.append(STANDARD[b2 and 0x3F])
			i += 3
		}

		when (bytes.size - i) {
			1 -> {
				val b0 = bytes[i].toInt() and 0xFF
				builder.append(STANDARD[b0 shr 2])
				builder.append(STANDARD[(b0 and 0x03) shl 4])
				builder.append("==")
			}

			2 -> {
				val b0 = bytes[i].toInt() and 0xFF
				val b1 = bytes[i + 1].toInt() and 0xFF
				builder.append(STANDARD[b0 shr 2])
				builder.append(STANDARD[((b0 and 0x03) shl 4) or (b1 shr 4)])
				builder.append(STANDARD[(b1 and 0x0F) shl 2])
				builder.append('=')
			}
		}

		return builder.toString()
	}

	private val DECODE_TABLE = IntArray(128) { -1 }.apply {
		for (i in URL_SAFE.indices) {
			this[URL_SAFE[i].code] = i
		}
		this['+'.code] = 62
		this['/'.code] = 63
	}

	fun decodeUrl(value: String): ByteArray {
		val output = ByteArrayOutputStream(value.length * 3 / 4 + 3)
		var buffer = 0
		var bits = 0

		for (char in value) {
			if (char == '=') break

			val code = char.code
			val digit = if (code < 128) DECODE_TABLE[code] else -1
			if (digit < 0) continue

			buffer = (buffer shl 6) or digit
			bits += 6

			if (bits >= 8) {
				bits -= 8
				output.write((buffer shr bits) and 0xFF)
			}
		}

		return output.toByteArray()
	}
}
