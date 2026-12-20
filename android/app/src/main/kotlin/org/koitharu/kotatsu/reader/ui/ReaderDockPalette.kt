package org.koitharu.kotatsu.reader.ui

import android.content.Context
import androidx.core.graphics.ColorUtils
import com.google.android.material.R as materialR
import org.koitharu.kotatsu.core.prefs.UiPackRuntime
import org.koitharu.kotatsu.core.util.ext.getThemeColor

/** Shared by the native manga controls and the Compose novel bar. Keep text legible over page art. */
internal class ReaderDockPalette(surface: Int, ink: Int, val accent: Int, val onAccent: Int) {
	constructor(context: Context) : this(
		context.getThemeColor(materialR.attr.colorSurface),
		context.getThemeColor(materialR.attr.colorOnSurface),
		context.getThemeColor(androidx.appcompat.R.attr.colorPrimary),
		context.getThemeColor(materialR.attr.colorOnPrimary),
	)

	private val getsu = UiPackRuntime.angularReader
	private val base = if (!getsu && ColorUtils.calculateLuminance(surface) < .5) {
		ColorUtils.blendARGB(surface, 0xFF101623.toInt(), .64f)
	} else surface
	val top = ColorUtils.blendARGB(base, accent, if (getsu) .045f else .085f)
	val bottom = ColorUtils.blendARGB(base, accent, .018f)
	val edge = ColorUtils.setAlphaComponent(if (getsu) accent else ink, if (getsu) 76 else 42)
	val rail = when {
		getsu -> ColorUtils.blendARGB(base, accent, .22f)
		// A neutral track: tinting it with the accent is what made the bar look blue
		!UiPackRuntime.readerFrost -> 0xFF333333.toInt()
		else -> ColorUtils.blendARGB(surface, ink, .2f)
	}
}
