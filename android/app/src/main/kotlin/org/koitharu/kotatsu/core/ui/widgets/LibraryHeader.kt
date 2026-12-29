package org.koitharu.kotatsu.core.ui.widgets

import android.content.Context
import android.graphics.drawable.GradientDrawable
import androidx.core.graphics.ColorUtils
import org.koitharu.kotatsu.core.util.ext.getThemeColor

internal fun libraryHeaderGradient(context: Context): GradientDrawable {
	val surface = context.getThemeColor(com.google.android.material.R.attr.colorSurface)
	val accent = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
	val pack = org.koitharu.kotatsu.core.prefs.UiPackRuntime
	val strength = when {
		!pack.screenGradient -> 0f
		ColorUtils.calculateLuminance(surface) < .5 -> pack.tint
		else -> pack.tint * .62f
	}
	return GradientDrawable(
		GradientDrawable.Orientation.TOP_BOTTOM,
		intArrayOf(ColorUtils.blendARGB(surface, accent, strength), surface),
	)
}

internal fun themedGlass(
	context: Context,
	topAlpha: Int = 215,
	bottomAlpha: Int = 194,
	circle: Boolean = false,
): GradientDrawable {
	val base = context.getThemeColor(com.google.android.material.R.attr.colorSurface)
	val primary = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
	val pack = org.koitharu.kotatsu.core.prefs.UiPackRuntime
	fun shade(amount: Float, alpha: Int) = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(base, primary, amount), alpha)
	val background = if (pack.screenGradient) {
		GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
			intArrayOf(shade(pack.tint, topAlpha), shade(pack.tint * .42f, bottomAlpha)))
	} else {
		GradientDrawable().apply { setColor(shade(pack.tint * .7f, (topAlpha + bottomAlpha) / 2)) }
	}
	return background.apply {
		if (circle) shape = GradientDrawable.OVAL else cornerRadius = pack.radius * context.resources.displayMetrics.density
		setStroke(context.resources.displayMetrics.density.toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(primary, 90))
	}
}

/** Share the dock surface and rim, including the black surface on AMOLED. */
internal fun topControlTint(context: Context, circle: Boolean = false, outlined: Boolean = false): GradientDrawable {
	val pack = org.koitharu.kotatsu.core.prefs.UiPackRuntime
	val frost = pack.topFrostActive
	val palette = dockColors(context, org.koitharu.kotatsu.core.prefs.DockFinish.SOLID)
	return GradientDrawable().apply {
		setColor(if (frost) ColorUtils.setAlphaComponent(palette.container, 153) else palette.container)
		if (circle) shape = GradientDrawable.OVAL else cornerRadius = pack.radius * context.resources.displayMetrics.density
		if (outlined) setStroke(context.resources.displayMetrics.density.toInt().coerceAtLeast(1),
			ColorUtils.setAlphaComponent(palette.unselectedContent, if (frost) 48 else 36))
	}
}
