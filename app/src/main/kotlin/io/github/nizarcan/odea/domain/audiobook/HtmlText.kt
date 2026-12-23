/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 Nizar Can
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.audiobook

private val SCRIPT_OR_STYLE_REGEX = Regex("(?is)<(script|style)[^>]*>.*?</\\1>")
private val BLOCK_BREAK_REGEX = Regex("(?i)<br\\s*/?>|</p\\s*>|</div\\s*>|</li\\s*>|</h[1-6]\\s*>")
private val HTML_TAG_REGEX = Regex("<[^>]+>")
private val NUMERIC_ENTITY_REGEX = Regex("&#(\\d+);")
private val EXCESS_NEWLINES_REGEX = Regex("\n{3,}")

/**
 * Converts the book descriptions coming from Audiobookshelf (raw HTML) into plain text so they can
 * be rendered by Compose safely, without a WebView.
 */
fun htmlToPlainText(html: String?): String? {
	if (html.isNullOrBlank()) return null

	var text = html
		.replace(SCRIPT_OR_STYLE_REGEX, "")
		.replace(BLOCK_BREAK_REGEX, "\n")
		.replace(HTML_TAG_REGEX, "")

	text = text
		.replace("&nbsp;", " ")
		.replace("&amp;", "&")
		.replace("&lt;", "<")
		.replace("&gt;", ">")
		.replace("&quot;", "\"")
		.replace("&#39;", "'")
		.replace("&apos;", "'")
		.replace("&mdash;", "—")
		.replace("&ndash;", "–")
		.replace("&hellip;", "…")
		.replace(NUMERIC_ENTITY_REGEX) { match ->
			match.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: ""
		}

	return text
		.lines()
		.joinToString("\n") { it.trim() }
		.replace(EXCESS_NEWLINES_REGEX, "\n\n")
		.trim()
		.ifBlank { null }
}
