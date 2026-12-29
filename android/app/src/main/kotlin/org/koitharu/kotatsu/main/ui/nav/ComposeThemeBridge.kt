package org.koitharu.kotatsu.main.ui.nav

import android.content.Context
import android.util.TypedValue
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.core.content.res.ResourcesCompat
import androidx.appcompat.R as appcompatR
import com.google.android.material.R as materialR

/**
 * Builds a Material3 [ColorScheme] by resolving the host theme's color attributes
 * (?attr/colorPrimary etc.). Uses the host Context's theme so day/night and dynamic-color
 * variants are picked up without re-implementing the resolution logic in Compose.
 */
fun composeColorSchemeFromTheme(context: Context, isDark: Boolean): ColorScheme {
	fun c(attr: Int, fallback: Color): Color {
		val tv = TypedValue()
		val resolved = context.theme.resolveAttribute(attr, tv, true)
		if (!resolved) return fallback
		val argb = if (tv.resourceId != 0) {
			ResourcesCompat.getColor(context.resources, tv.resourceId, context.theme)
		} else {
			tv.data
		}
		return Color(argb)
	}

	val base = if (isDark) darkColorScheme() else lightColorScheme()
	val scheme = base.copy(
		primary = c(appcompatR.attr.colorPrimary, base.primary),
		onPrimary = c(materialR.attr.colorOnPrimary, base.onPrimary),
		primaryContainer = c(materialR.attr.colorPrimaryContainer, base.primaryContainer),
		onPrimaryContainer = c(materialR.attr.colorOnPrimaryContainer, base.onPrimaryContainer),
		secondary = c(materialR.attr.colorSecondary, base.secondary),
		onSecondary = c(materialR.attr.colorOnSecondary, base.onSecondary),
		secondaryContainer = c(materialR.attr.colorSecondaryContainer, base.secondaryContainer),
		onSecondaryContainer = c(materialR.attr.colorOnSecondaryContainer, base.onSecondaryContainer),
		tertiary = c(materialR.attr.colorTertiary, base.tertiary),
		onTertiary = c(materialR.attr.colorOnTertiary, base.onTertiary),
		background = c(materialR.attr.colorSurface, base.background),
		onBackground = c(materialR.attr.colorOnSurface, base.onBackground),
		surface = c(materialR.attr.colorSurface, base.surface),
		surfaceVariant = c(materialR.attr.colorSurfaceVariant, base.surfaceVariant),
		surfaceContainerLowest = c(materialR.attr.colorSurfaceContainerLowest, base.surfaceContainerLowest),
		surfaceContainerLow = c(materialR.attr.colorSurfaceContainerLow, base.surfaceContainerLow),
		surfaceBright = c(materialR.attr.colorSurfaceBright, base.surfaceBright),
		surfaceDim = c(materialR.attr.colorSurfaceDim, base.surfaceDim),
		surfaceTint = c(appcompatR.attr.colorPrimary, base.surfaceTint),
		onSurface = c(materialR.attr.colorOnSurface, base.onSurface),
		surfaceContainer = c(materialR.attr.colorSurfaceContainer, base.surfaceContainer),
		surfaceContainerHigh = c(materialR.attr.colorSurfaceContainerHigh, base.surfaceContainerHigh),
		surfaceContainerHighest = c(materialR.attr.colorSurfaceContainerHighest, base.surfaceContainerHighest),
		onSurfaceVariant = c(materialR.attr.colorOnSurfaceVariant, base.onSurfaceVariant),
		outline = c(materialR.attr.colorOutline, base.outline),
		outlineVariant = c(materialR.attr.colorOutlineVariant, base.outlineVariant),
	)
	if (!isDark || !org.koitharu.kotatsu.core.prefs.UiPackRuntime.amoled) return scheme
	// Keep raised surfaces distinguishable without Material's gray elevation wash.
	fun raised(amount: Float) = androidx.compose.ui.graphics.lerp(Color.Black, scheme.primary, amount)
	return scheme.copy(
		background = Color.Black, surface = Color.Black, surfaceDim = Color.Black,
		surfaceTint = Color.Transparent, surfaceContainerLowest = Color.Black,
		surfaceContainerLow = raised(.035f), surfaceContainer = raised(.055f),
		surfaceContainerHigh = raised(.075f), surfaceContainerHighest = raised(.10f),
		surfaceVariant = raised(.095f), surfaceBright = raised(.12f),
	)
}
