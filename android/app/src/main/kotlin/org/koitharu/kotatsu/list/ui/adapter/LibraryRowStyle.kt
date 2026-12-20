package org.koitharu.kotatsu.list.ui.adapter

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.google.android.material.R as materialR
import org.koitharu.kotatsu.core.prefs.UiPackRuntime
import org.koitharu.kotatsu.core.util.ext.getThemeColor

internal fun View.styleLibraryRow(title: TextView, detailed: Boolean) {
	val d = resources.displayMetrics.density
	val getsu = UiPackRuntime.angularLibrary
	val surface = context.getThemeColor(materialR.attr.colorSurface)
	val raised = context.getThemeColor(materialR.attr.colorSurfaceContainer)
	val foreground = context.getThemeColor(materialR.attr.colorOnSurface)
	val accent = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
	val panel = GradientDrawable(
		GradientDrawable.Orientation.LEFT_RIGHT,
		intArrayOf(ColorUtils.blendARGB(raised, accent, .05f), ColorUtils.blendARGB(surface, raised, .7f)),
	).apply {
		cornerRadius = d * when {
			getsu -> 2f
			detailed -> 20f
			else -> 16f
		}
		setStroke(d.toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(foreground, 24))
	}
	background = RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 48)), panel, null)
	if (detailed) {
		val inset = (10 * d).toInt()
		setPadding(inset, inset, inset, inset)
	}
	title.setTypeface(title.typeface, Typeface.BOLD)
	title.setTextColor(foreground)
	title.letterSpacing = if (getsu) .015f else -.01f
}
