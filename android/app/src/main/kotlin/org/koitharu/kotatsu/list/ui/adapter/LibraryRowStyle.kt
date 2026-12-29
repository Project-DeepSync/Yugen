package org.koitharu.kotatsu.list.ui.adapter

import android.content.res.ColorStateList
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.RoundRectShape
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
	val radius = d * when {
		getsu -> 2f
		detailed -> 20f
		else -> 16f
	}
	val panel = ShapeDrawable(RoundRectShape(FloatArray(8) { radius }, null, null)).apply {
		paint.color = raised
		paint.isAntiAlias = true
		if (UiPackRuntime.screenGradient) {
			val rtl = this@styleLibraryRow.layoutDirection == View.LAYOUT_DIRECTION_RTL
			val base = ColorUtils.blendARGB(surface, raised, .8f)
			val glow = ColorUtils.blendARGB(raised, accent, .055f)
			// Dither the small range of dark shades instead of showing vertical colour bands.
			paint.isDither = true
			shaderFactory = object : ShapeDrawable.ShaderFactory() {
				override fun resize(width: Int, height: Int): Shader {
					val centre = if (rtl) .88f else .12f
					return RadialGradient(
						width * centre, height * .5f, (width * .92f).coerceAtLeast(1f),
						intArrayOf(glow, ColorUtils.blendARGB(glow, base, .72f), base),
						floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP,
					)
				}
			}
		}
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
