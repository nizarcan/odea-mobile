/*
 * Odea, an Audiobookshelf client for Android (fork of Navic)
 * Copyright (c) 2026 paige
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.nizarcan.odea.domain.model.settings

// Preferences store ordinals. Append new designs to preserve existing selections.
enum class AppIconVariant(
	val activityName: String
) {
	Default("MainActivityDefault"),
	Inverted("MainActivityInverted"),
	Jam("MainActivityJam"),
	Knurl("MainActivityKnurl"),
	HiFi("MainActivityHiFi"),
	Ember("MainActivityEmber"),
	Brass("MainActivityBrass"),
	Cobalt("MainActivityCobalt"),
	Frost("MainActivityFrost"),
	Neon("MainActivityNeon"),
	Solar("MainActivitySolar"),
	Gilt("MainActivityGilt"),
	Papercut("MainActivityPapercut"),
	Stitch("MainActivityStitch"),
	Walnut("MainActivityWalnut"),
	Fuzz("MainActivityFuzz"),
	Mylar("MainActivityMylar"),
	Confetti("MainActivityConfetti"),
	Gummy("MainActivityGummy"),
	Riso("MainActivityRiso"),
	Arcade("MainActivityArcade"),
	Pop("MainActivityPop"),
	Spectrum("MainActivitySpectrum"),
	Prism("MainActivityPrism"),
	Kintsugi("MainActivityKintsugi"),
	Pearl("MainActivityPearl"),
	Magma("MainActivityMagma"),
	Waveform("MainActivityWaveform"),
	Vinyl("MainActivityVinyl"),
	Matrix("MainActivityMatrix"),
	Tuner("MainActivityTuner"),
	Nightfall("MainActivityNightfall"),
	Bookmark("MainActivityBookmark"),
	Sunset("MainActivitySunset"),
	Seigaiha("MainActivitySeigaiha"),
	Bauhaus("MainActivityBauhaus"),
	Fold("MainActivityFold"),
	Coil("MainActivityCoil"),
	Scanline("MainActivityScanline"),
	Blueprint("MainActivityBlueprint");

	val displayName: String
		get() = if (this == HiFi) "Hi-Fi" else name

	companion object {
		val displayOrder = buildList {
			addAll(entries - Blueprint)
			add(2, Blueprint)
		}
	}
}
