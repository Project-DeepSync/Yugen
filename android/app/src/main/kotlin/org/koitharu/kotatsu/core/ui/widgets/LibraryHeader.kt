package org.koitharu.kotatsu.core.ui.widgets

import android.content.Context
import android.graphics.drawable.GradientDrawable
import androidx.core.graphics.ColorUtils
import org.koitharu.kotatsu.core.util.ext.getThemeColor

internal fun libraryHeaderGradient(context: Context): GradientDrawable {
	val surface = context.getThemeColor(com.google.android.material.R.attr.colorSurface)
	val accent = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
	val strength = if (ColorUtils.calculateLuminance(surface) < .5) .085f else .045f
	return GradientDrawable(
		GradientDrawable.Orientation.TOP_BOTTOM,
		intArrayOf(ColorUtils.blendARGB(surface, accent, strength), surface),
	)
}
