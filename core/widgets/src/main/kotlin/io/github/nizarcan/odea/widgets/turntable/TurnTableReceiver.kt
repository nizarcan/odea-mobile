/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.widgets.turntable

import io.github.nizarcan.odea.widgets.nowplaying.NowPlayingReceiver

class TurnTableReceiver : NowPlayingReceiver() {
	override val widgetClass = TurnTableWidget::class.java
}
