package org.koitharu.kotatsu.favourites.ui.container

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.google.android.material.tabs.TabLayout
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import com.google.android.material.R as materialR
import com.google.android.material.tabs.TabLayoutMediator.TabConfigurationStrategy
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.ui.util.PopupMenuMediator

class FavouritesTabConfigurationStrategy(
	private val adapter: FavouritesContainerAdapter,
	private val viewModel: FavouritesContainerViewModel,
	private val router: AppRouter,
) : TabConfigurationStrategy {

	override fun onConfigureTab(tab: TabLayout.Tab, position: Int) {
		val item = adapter.getItem(position)
		val label = item.title ?: tab.view.context.getString(R.string.all_favourites)
		tab.contentDescription = "$label, ${item.count}"
		tab.customView = categoryPill(tab.view.context, label, item.count)
		tab.tag = item
		PopupMenuMediator(
			FavouriteTabPopupMenuProvider(tab.view.context, router, viewModel, item.id)
		).attach(tab.view)
	}

	private fun categoryPill(context: Context, label: String, count: Int): LinearLayout {
		val d = context.resources.displayMetrics.density
		fun dp(value: Int) = (value * d).toInt()
		val selected = intArrayOf(android.R.attr.state_selected)
		val normal = intArrayOf()
		val accent = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
		val onAccent = context.getThemeColor(materialR.attr.colorOnPrimary)
		val ink = context.getThemeColor(materialR.attr.colorOnSurfaceVariant)
		val colors = ColorStateList(arrayOf(selected, normal), intArrayOf(onAccent, ink))

		fun pill(fill: Int) = GradientDrawable().apply {
			cornerRadius = 24 * d
			setColor(fill)
		}
		fun text(value: String) = TextView(context).apply {
			text = value
			setTextColor(colors)
			textSize = 14f
			typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
			gravity = Gravity.CENTER
			isSingleLine = true
			includeFontPadding = false
		}
		return LinearLayout(context).apply {
			gravity = Gravity.CENTER
			minimumHeight = dp(36)
			setPadding(dp(13), dp(6), dp(13), dp(6))
			background = StateListDrawable().apply {
				setEnterFadeDuration(150)
				addState(selected, pill(accent))
				addState(normal, pill(android.graphics.Color.TRANSPARENT))
			}
			addView(text(label).apply {
				maxWidth = (resources.displayMetrics.widthPixels * .55f).toInt()
				ellipsize = android.text.TextUtils.TruncateAt.END
			})
			addView(text(count.toString()).apply {
				textSize = 11f
				setPadding(dp(6), dp(2), dp(6), dp(2))
				background = StateListDrawable().apply {
					addState(selected, pill(ColorUtils.setAlphaComponent(onAccent, 26)))
					addState(normal, pill(android.graphics.Color.TRANSPARENT))
				}
			}, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(7) })
		}
	}
}
