/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.ui.util

import androidx.core.net.toUri
import java.net.InetAddress

object AddressUtil {
	fun isAddressLocal(address: String): Boolean {
		return InetAddress.getByName(address).isLinkLocalAddress
	}

	fun extractHostFromUri(uri: String): String? {
		return uri.toUri().host
	}
}
