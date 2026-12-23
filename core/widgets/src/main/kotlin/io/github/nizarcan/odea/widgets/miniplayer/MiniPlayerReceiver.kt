/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.widgets.miniplayer

import io.github.nizarcan.odea.widgets.nowplaying.NowPlayingReceiver

class MiniPlayerReceiver : NowPlayingReceiver() {
	override val widgetClass = MiniPlayerWidget::class.java
}
