package org.koitharu.kotatsu.core.ui.widgets

import android.content.Context
import android.graphics.drawable.GradientDrawable
import androidx.core.graphics.ColorUtils
import org.koitharu.kotatsu.core.util.ext.getThemeColor

internal fun libraryHeaderGradient(context: Context): GradientDrawable {
	val surface = context.getThemeColor(com.google.android.material.R.attr.colorSurface)
	val accent = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
	val strength = if (ColorUtils.calculateLuminance(surface) < .5) org.koitharu.kotatsu.core.prefs.UiPackRuntime.tint else org.koitharu.kotatsu.core.prefs.UiPackRuntime.tint * .62f
	return GradientDrawable(
		GradientDrawable.Orientation.TOP_BOTTOM,
		intArrayOf(ColorUtils.blendARGB(surface, accent, strength), surface),
	)
}

/** Alphas of the accent glass when the top controls are frosted: lower, so the blur behind shows through. */
internal const val FROST_TOP_ALPHA = 185
internal const val FROST_BOTTOM_ALPHA = 165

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
	return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
		intArrayOf(shade(pack.tint, topAlpha), shade(pack.tint * .42f, bottomAlpha))).apply {
		if (circle) shape = GradientDrawable.OVAL else cornerRadius = pack.radius * context.resources.displayMetrics.density
		setStroke(context.resources.displayMetrics.density.toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(primary, 90))
	}
}

/**
 * The accent glass for a top control. With frosted glass on, it is the same glass the blurred controls use,
 * so a control drawn without the blur (Explore, the tab transition) cannot look different from one with it.
 */
internal fun topControlTint(context: Context, circle: Boolean = false): GradientDrawable =
	if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.topFrostActive) {
		themedGlass(context, FROST_TOP_ALPHA, FROST_BOTTOM_ALPHA, circle)
	} else {
		themedGlass(context, circle = circle)
	}
