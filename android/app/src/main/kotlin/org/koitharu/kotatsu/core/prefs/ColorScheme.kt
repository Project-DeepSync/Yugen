package org.koitharu.kotatsu.core.prefs

import androidx.annotation.Keep
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import org.koitharu.kotatsu.R

@Keep
enum class ColorScheme(
	@StyleRes val styleResId: Int,
	@StringRes val titleResId: Int,
) {

	DEFAULT(R.style.ThemeOverlay_Kotatsu_Totoro, R.string.theme_name_totoro),
	EXPRESSIVE(R.style.ThemeOverlay_Kotatsu_Expressive, R.string.theme_name_expressive),
	DYNAMIC(R.style.ThemeOverlay_Kotatsu_Dynamic, R.string.theme_name_dynamic),
	MIKU(R.style.ThemeOverlay_Kotatsu_Miku, R.string.theme_name_miku),
	RENA(R.style.ThemeOverlay_Kotatsu_Asuka, R.string.theme_name_asuka),
	FROG(R.style.ThemeOverlay_Kotatsu_Mion, R.string.theme_name_mion),
	BLUEBERRY(R.style.ThemeOverlay_Kotatsu_Rikka, R.string.theme_name_rikka),
	SAKURA(R.style.ThemeOverlay_Kotatsu_Sakura, R.string.theme_name_sakura),
	MAMIMI(R.style.ThemeOverlay_Kotatsu_Mamimi, R.string.theme_name_mamimi),
	KANADE(R.style.ThemeOverlay_Kotatsu_Kanade, R.string.theme_name_kanade),
	ITSUKA(R.style.ThemeOverlay_Kotatsu_Itsuka, R.string.theme_name_itsuka),
	SHANA(R.style.ThemeOverlay_Kotatsu_Shana, R.string.theme_name_shana),
	LIME(R.style.ThemeOverlay_Kotatsu_Lime, R.string.theme_name_lime),
	AMBER(R.style.ThemeOverlay_Kotatsu_Amber, R.string.theme_name_amber),
	SKY(R.style.ThemeOverlay_Kotatsu_Sky, R.string.theme_name_sky),
	GETSU(R.style.ThemeOverlay_Kotatsu_Getsu, R.string.theme_name_getsu),
	MIDNIGHT(R.style.ThemeOverlay_Kotatsu_Midnight, R.string.theme_name_midnight),
	EMERALD(R.style.ThemeOverlay_Kotatsu_Emerald, R.string.theme_name_emerald),
	ROYAL(R.style.ThemeOverlay_Kotatsu_Royal, R.string.theme_name_royal),
	CRIMSON(R.style.ThemeOverlay_Kotatsu_Crimson, R.string.theme_name_crimson),
	SLATE_AMBER(R.style.ThemeOverlay_Kotatsu_SlateAmber, R.string.theme_name_slate_amber),
	;

	companion object {

		val default: ColorScheme get() = EXPRESSIVE

		fun getAvailableList(): List<ColorScheme> = entries
	}
}
