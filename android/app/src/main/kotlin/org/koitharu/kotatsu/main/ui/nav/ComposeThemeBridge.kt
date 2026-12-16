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

	if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.isGetsu) {
        val ink = Color(0xFF070709)
        val silver = Color(0xFFE8ECF4)
        val muted = Color(0xFFA0A7B9)
        return darkColorScheme(
            primary = c(appcompatR.attr.colorPrimary, silver),
            onPrimary = c(materialR.attr.colorOnPrimary, ink),
            primaryContainer = c(materialR.attr.colorPrimaryContainer, muted),
            onPrimaryContainer = c(materialR.attr.colorOnPrimaryContainer, silver), secondary = silver, onSecondary = ink,
            secondaryContainer = Color(0xFF22242F), onSecondaryContainer = silver,
            tertiary = Color(0xFFF5C451), onTertiary = ink, background = ink, onBackground = silver,
            surface = ink, onSurface = silver, onSurfaceVariant = muted, surfaceVariant = Color(0xFF191B24),
            surfaceContainerLowest = ink, surfaceContainerLow = Color(0xFF0A0B0F),
            surfaceContainer = Color(0xFF0D0E13), surfaceContainerHigh = Color(0xFF14161D),
            surfaceContainerHighest = Color(0xFF22242C), outline = Color(0xFF565966), outlineVariant = Color(0xFF30323C))
    }
    val base = if (isDark) darkColorScheme() else lightColorScheme()
	return base.copy(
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
		surface = c(materialR.attr.colorSurface, base.surface),
		onSurface = c(materialR.attr.colorOnSurface, base.onSurface),
		surfaceContainer = c(materialR.attr.colorSurfaceContainer, base.surfaceContainer),
		surfaceContainerHigh = c(materialR.attr.colorSurfaceContainerHigh, base.surfaceContainerHigh),
		surfaceContainerHighest = c(materialR.attr.colorSurfaceContainerHighest, base.surfaceContainerHighest),
		onSurfaceVariant = c(materialR.attr.colorOnSurfaceVariant, base.onSurfaceVariant),
		outline = c(materialR.attr.colorOutline, base.outline),
		outlineVariant = c(materialR.attr.colorOutlineVariant, base.outlineVariant),
	)
}
