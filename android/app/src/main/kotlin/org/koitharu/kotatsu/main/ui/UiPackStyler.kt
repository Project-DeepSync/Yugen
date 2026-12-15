package org.koitharu.kotatsu.main.ui

import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import androidx.core.view.updateLayoutParams
import com.google.android.material.navigationrail.NavigationRailView
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.UiLook
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import com.google.android.material.R as materialR

/** Shapes the side rail for the packs that use one. Shinkai floats as a rounded card; Yomi is a flat, labelled pane. */
object UiPackStyler {

	fun styleRail(rail: NavigationRailView?, look: UiLook) {
		rail ?: return
		val d = rail.resources.displayMetrics.density
		when (look) {
			UiLook.SHINKAI -> {
				// the app's nav pill, vertical: a floating rounded rail with a tonal pill on the selected item
				rail.labelVisibilityMode = com.google.android.material.navigation.NavigationBarView.LABEL_VISIBILITY_UNLABELED
				rail.background = GradientDrawable().apply {
					cornerRadius = 28 * d
					setColor(rail.context.getThemeColor(materialR.attr.colorSurfaceContainer))
				}
				rail.elevation = 0f
				rail.updateLayoutParams<ViewGroup.MarginLayoutParams> {
					topMargin = (12 * d).toInt(); bottomMargin = (12 * d).toInt(); marginStart = (12 * d).toInt()
				}
			}
			UiLook.YOMI -> {
				// Fluent navigation pane: flat, icons with labels, no pill
				rail.labelVisibilityMode = com.google.android.material.navigation.NavigationBarView.LABEL_VISIBILITY_LABELED
				rail.setBackgroundColor(rail.context.getThemeColor(materialR.attr.colorSurfaceContainerLow))
				rail.elevation = 0f
				rail.itemActiveIndicatorColor = android.content.res.ColorStateList.valueOf(
					rail.context.getThemeColor(materialR.attr.colorSurfaceContainerHighest),
				)
			}
			else -> Unit
		}
	}
}
