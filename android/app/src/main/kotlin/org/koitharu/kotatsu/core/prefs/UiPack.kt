package org.koitharu.kotatsu.core.prefs

import androidx.annotation.DrawableRes
import androidx.annotation.Keep
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import org.koitharu.kotatsu.R

/**
 * A UI pack changes the whole look and structure of the app (navigation, shapes, covers, startup screen), never what it does.
 * Shinkai is not a pack of its own: it is a switch on [YUGEN] (see [UiLook]).
 */
@Keep
enum class UiPack(
	@StyleRes val styleRes: Int,
	@StringRes val titleRes: Int,
	@StringRes val descRes: Int,
	val defaultFont: UiFont?,
	val colorScheme: ColorScheme?,
) {
	YUGEN(R.style.ThemeOverlay_Pack_Yugen, R.string.ds_pack_yugen, R.string.ds_pack_yugen_desc, null, null),
	YOMI(R.style.ThemeOverlay_Pack_Yomi, R.string.ds_pack_yomi, R.string.ds_pack_yomi_desc, UiFont.OPEN_SANS, null),
	GETSU(R.style.ThemeOverlay_Pack_Getsu, R.string.ds_pack_getsu, R.string.ds_pack_getsu_desc, UiFont.INTER, ColorScheme.GETSU),
}

/** What is actually on screen: the pack plus the Shinkai switch. */
@Keep
enum class UiLook(@StyleRes val styleRes: Int, val railNav: Boolean, val titleOverCover: Boolean) {
	YUGEN(R.style.ThemeOverlay_Pack_Yugen, false, true),
	SHINKAI(R.style.ThemeOverlay_Pack_Shinkai, true, true),
	YOMI(R.style.ThemeOverlay_Pack_Yomi, true, false),
	GETSU(R.style.ThemeOverlay_Pack_Getsu, false, true),
}

@Keep
enum class ListAnimStyle { RISE, FADE, ZOOM }

@Keep
enum class UiFont(@StyleRes val styleRes: Int, val label: String, val kind: String, val license: String, val key: String) {
	NUNITO(R.style.ThemeOverlay_Font_Nunito, "Nunito", "Rounded", "OFL-1.1", "nunito"),
	INTER(R.style.ThemeOverlay_Font_Inter, "Inter", "Sans", "OFL-1.1", "inter"),
	LEXEND(R.style.ThemeOverlay_Font_Lexend, "Lexend", "Readable", "OFL-1.1", "lexend"),
	OPEN_SANS(R.style.ThemeOverlay_Font_Opensans, "Open Sans", "Sans", "OFL-1.1", "opensans"),
	ATKINSON(R.style.ThemeOverlay_Font_Atkinson, "Atkinson Hyperlegible", "Readable", "OFL-1.1", "atkinson"),
	OPEN_DYSLEXIC(R.style.ThemeOverlay_Font_Opendyslexic, "OpenDyslexic", "Readable", "OFL-1.1", "opendyslexic"),
	MERRIWEATHER(R.style.ThemeOverlay_Font_Merriweather, "Merriweather", "Serif", "OFL-1.1", "merriweather"),
	MONO(R.style.ThemeOverlay_Font_Mono, "DejaVu Sans Mono", "Monospace", "Bitstream Vera", "mono");

	fun fontRes(role: String): Int = when (key to role) {
		"nunito" to "body" -> R.font.pack_nunito_body
		"nunito" to "medium" -> R.font.pack_nunito_medium
		"nunito" to "heading" -> R.font.pack_nunito_heading
		"nunito" to "bold" -> R.font.pack_nunito_bold
		"inter" to "body" -> R.font.pack_inter_body
		"inter" to "medium" -> R.font.pack_inter_medium
		"inter" to "heading" -> R.font.pack_inter_heading
		"inter" to "bold" -> R.font.pack_inter_bold
		"lexend" to "body" -> R.font.pack_lexend_body
		"lexend" to "medium" -> R.font.pack_lexend_medium
		"lexend" to "heading" -> R.font.pack_lexend_heading
		"lexend" to "bold" -> R.font.pack_lexend_bold
		"opensans" to "body" -> R.font.pack_opensans_body
		"opensans" to "medium" -> R.font.pack_opensans_medium
		"opensans" to "heading" -> R.font.pack_opensans_heading
		"opensans" to "bold" -> R.font.pack_opensans_bold
		"atkinson" to "body" -> R.font.pack_atkinson_body
		"atkinson" to "medium" -> R.font.pack_atkinson_medium
		"atkinson" to "heading" -> R.font.pack_atkinson_heading
		"atkinson" to "bold" -> R.font.pack_atkinson_bold
		"opendyslexic" to "body" -> R.font.pack_opendyslexic_body
		"opendyslexic" to "medium" -> R.font.pack_opendyslexic_medium
		"opendyslexic" to "heading" -> R.font.pack_opendyslexic_heading
		"opendyslexic" to "bold" -> R.font.pack_opendyslexic_bold
		"merriweather" to "body" -> R.font.pack_merriweather_body
		"merriweather" to "medium" -> R.font.pack_merriweather_medium
		"merriweather" to "heading" -> R.font.pack_merriweather_heading
		"merriweather" to "bold" -> R.font.pack_merriweather_bold
		"mono" to "body" -> R.font.pack_mono_body
		"mono" to "medium" -> R.font.pack_mono_medium
		"mono" to "heading" -> R.font.pack_mono_heading
		else -> R.font.pack_mono_bold
	}
}

@Keep
enum class NavIconSet(val label: String, val license: String, private val prefix: String) {
	LUCIDE("Lucide", "ISC", "lucide"),
	TABLER("Tabler", "MIT", "tabler"),
	PHOSPHOR("Phosphor", "MIT", "phosphor"),
	MATERIAL("Material Symbols", "Apache-2.0", "material");

	@DrawableRes
	fun iconFor(item: NavItem): Int = when (this) {
		LUCIDE -> when (item) {
			NavItem.HOME -> R.drawable.ic_pk_lucide_home; NavItem.HISTORY -> R.drawable.ic_pk_lucide_clock
			NavItem.FAVORITES -> R.drawable.ic_pk_lucide_heart; NavItem.LOCAL -> R.drawable.ic_pk_lucide_local
			NavItem.EXPLORE -> R.drawable.ic_pk_lucide_explore; NavItem.SUGGESTIONS -> R.drawable.ic_pk_lucide_suggest
			NavItem.FEED -> R.drawable.ic_pk_lucide_feed; NavItem.UPDATED -> R.drawable.ic_pk_lucide_updated
			NavItem.BOOKMARKS -> R.drawable.ic_pk_lucide_bookmark
		}
		TABLER -> when (item) {
			NavItem.HOME -> R.drawable.ic_pk_tabler_home; NavItem.HISTORY -> R.drawable.ic_pk_tabler_clock
			NavItem.FAVORITES -> R.drawable.ic_pk_tabler_heart; NavItem.LOCAL -> R.drawable.ic_pk_tabler_local
			NavItem.EXPLORE -> R.drawable.ic_pk_tabler_explore; NavItem.SUGGESTIONS -> R.drawable.ic_pk_tabler_suggest
			NavItem.FEED -> R.drawable.ic_pk_tabler_feed; NavItem.UPDATED -> R.drawable.ic_pk_tabler_updated
			NavItem.BOOKMARKS -> R.drawable.ic_pk_tabler_bookmark
		}
		PHOSPHOR -> when (item) {
			NavItem.HOME -> R.drawable.ic_pk_phosphor_home; NavItem.HISTORY -> R.drawable.ic_pk_phosphor_clock
			NavItem.FAVORITES -> R.drawable.ic_pk_phosphor_heart; NavItem.LOCAL -> R.drawable.ic_pk_phosphor_local
			NavItem.EXPLORE -> R.drawable.ic_pk_phosphor_explore; NavItem.SUGGESTIONS -> R.drawable.ic_pk_phosphor_suggest
			NavItem.FEED -> R.drawable.ic_pk_phosphor_feed; NavItem.UPDATED -> R.drawable.ic_pk_phosphor_updated
			NavItem.BOOKMARKS -> R.drawable.ic_pk_phosphor_bookmark
		}
		MATERIAL -> when (item) {
			NavItem.HOME -> R.drawable.ic_pk_material_home; NavItem.HISTORY -> R.drawable.ic_pk_material_clock
			NavItem.FAVORITES -> R.drawable.ic_pk_material_heart; NavItem.LOCAL -> R.drawable.ic_pk_material_local
			NavItem.EXPLORE -> R.drawable.ic_pk_material_explore; NavItem.SUGGESTIONS -> R.drawable.ic_pk_material_suggest
			NavItem.FEED -> R.drawable.ic_pk_material_feed; NavItem.UPDATED -> R.drawable.ic_pk_material_updated
			NavItem.BOOKMARKS -> R.drawable.ic_pk_material_bookmark
		}
	}
}
