package org.koitharu.kotatsu.core.prefs

import androidx.annotation.Keep

@Keep
enum class DockStyle(val label: String, val floating: Boolean) {
	CLASSIC("Continue + mode", true),
	PILL("Expanding pill", true),
	DOT("Minimal dot", false),
	EDGE("Edge to edge", false),
	EDGE_SHARP("Edge to edge · Sharp", false),
	SPLIT("Split islands", true),
}

@Keep
enum class ContinueStyle(val label: String, val group: String) {
	STANDARD("Standard", "Original"),
	FLAT("Flat", "Original"),
	GLASS("Unified glass", "Docked"),
	SPLIT("Split floating", "Docked"),
	SLIM("Slim capsule", "Docked"),
	TINTED("Atmospheric tint", "Docked"),
	DECK("Two-tier glass", "Integrated"),
	DUAL("Merged split", "Integrated"),
	GRADIENT("Cover gradient", "Integrated"),
	COMPACT("Collapsible", "Integrated");

	val custom get() = this != STANDARD && this != FLAT
	val integrated get() = this == DECK || this == DUAL || this == GRADIENT || this == COMPACT
	companion object {
		fun from(value: String?) = entries.firstOrNull { it.name == value } ?: STANDARD
	}
}
