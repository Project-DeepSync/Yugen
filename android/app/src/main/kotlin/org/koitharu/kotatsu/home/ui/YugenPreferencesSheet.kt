package org.koitharu.kotatsu.home.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import com.google.android.material.R as materialR
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.materialswitch.MaterialSwitch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import org.koitharu.kotatsu.home.ui.model.StreamingKind

/**
* Yugen preferences: opened by tapping the YUGEN wordmark on Home. Holds what used to sit in Home's
* three-dots menu (filters, metadata) plus Incognito mode and the Home layout (banner and carousels).
*/
object YugenPreferencesSheet {

	class State(
		val incognito: Boolean,
		val filterCount: Int,
		/** Name of the metadata provider in use ("AniList", "Sources"...). */
		val metadataName: String,
		/** "Panels · 9 carousels on". */
		val layoutSummary: String,
		/** What Streaming opens on, or null when the mode fan splits it into Anime and TV & Movies. */
		val streamingDefault: StreamingKind?,
	)

	fun show(
		context: Context,
		state: State,
		onIncognito: (Boolean) -> Unit,
		onStreamingDefault: (StreamingKind?) -> Unit,
		onFilters: () -> Unit,
		onMetadata: () -> Unit,
		onLayout: () -> Unit,
		onDismiss: () -> Unit = {},
	) {
		val title = if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularLibrary) "GETSU PREFERENCES" else context.getString(R.string.ds_yugen_prefs)
		with(Sheet(context, title)) {
			dialog.setOnDismissListener { onDismiss() }
			card(R.drawable.ic_account_circle, accent = ui.primary, title = "Profile",
				subtitle = "View and edit your Community profile", trailing = null, aboveHeading = true) {
				dialog.dismiss()
				org.koitharu.kotatsu.community.openProfile(context)
			}
			// Incognito mode: flips right here, the sheet stays open
			val incognitoSwitch = MaterialSwitch(context).apply {
				isChecked = state.incognito
				setOnCheckedChangeListener { _, on -> onIncognito(on) }
			}
			card(
				icon = R.drawable.ic_incognito,
				title = context.getString(R.string.incognito_mode),
				subtitle = context.getString(R.string.ds_prefs_incognito_desc),
				trailing = incognitoSwitch,
				onClick = { incognitoSwitch.toggle() },
			)

			card(
				icon = R.drawable.ic_home_filter,
				title = context.getString(R.string.ds_prefs_filters),
				subtitle = context.getString(R.string.ds_prefs_filters_desc),
				trailing = if (state.filterCount > 0) {
					ui.text(context.getString(R.string.ds_prefs_filters_active, state.filterCount), 12f, ui.onSurface, bold = true).apply {
						setPadding(ui.dp(10), ui.dp(5), ui.dp(10), ui.dp(5))
						background = GradientDrawable().apply {
							cornerRadius = if (getsu) 0f else ui.dp(8).toFloat()
							setColor(ColorUtils.setAlphaComponent(ui.onSurface, 30))
						}
					}
				} else {
					null
				},
				onClick = { dialog.dismiss(); onFilters() },
			)

			card(
				icon = R.drawable.ic_manga_source,
				title = context.getString(R.string.ds_prefs_metadata),
				subtitle = context.getString(R.string.ds_prefs_metadata_active, state.metadataName),
				trailing = ui.text(context.getString(R.string.ds_prefs_configure) + "  \u203A", 13f, ui.onSurfaceVariant),
				onClick = { dialog.dismiss(); onMetadata() },
			)

			// Streaming default: picked right here (Off / Anime / TV & Movies), the sheet stays open
			val streamingAccent = ui.primary
			var streamingPicked = state.streamingDefault
			fun streamingSummary(kind: StreamingKind?): String = if (kind == null) {
				context.getString(R.string.ds_prefs_streaming_split)
			} else {
				context.getString(kind.titleRes)
			}
			val streamingTitle = ui.titleBlock(
				context.getString(R.string.ds_streaming_default),
				streamingSummary(streamingPicked),
				ui.onSurfaceVariant,
			)
			val streamingSubtitle = streamingTitle.getChildAt(1) as TextView
			val streamingOptions: List<StreamingKind?> = listOf(null) + StreamingKind.entries
			val streamingSegments = ArrayList<TextView>()
			fun paintStreamingSegments() {
				streamingSegments.forEachIndexed { index, view ->
					val selected = streamingOptions[index] == streamingPicked
					view.isSelected = selected
					view.background = GradientDrawable().apply {
						cornerRadius = if (getsu) 0f else ui.dp(14).toFloat()
						setColor(if (selected) streamingAccent else ColorUtils.setAlphaComponent(ui.onSurface, 24))
					}
					view.setTextColor(if (selected) context.getThemeColor(materialR.attr.colorOnPrimary) else ui.onSurface)
				}
			}
			val streamingRow = LinearLayout(context).apply {
				orientation = LinearLayout.HORIZONTAL
				streamingOptions.forEachIndexed { index, kind ->
					val label = if (kind == null) {
						context.getString(R.string.ds_streaming_default_off)
					} else {
						context.getString(kind.titleRes)
					}
					val view = ui.text(label, 14f, ui.onSurface, bold = true).apply {
						gravity = Gravity.CENTER
						setPadding(ui.dp(8), ui.dp(10), ui.dp(8), ui.dp(10))
						isClickable = true
						isFocusable = true
						setOnClickListener {
							if (streamingPicked != kind) {
								streamingPicked = kind
								paintStreamingSegments()
								streamingSubtitle.text = streamingSummary(kind)
								onStreamingDefault(kind)
							}
						}
					}
					streamingSegments += view
					addView(view, LinearLayout.LayoutParams(0, -2, 1f).apply { if (index > 0) marginStart = ui.dp(6) })
				}
			}
			paintStreamingSegments()
			val streamingTile = ImageView(context).apply {
				setImageResource(R.drawable.ic_streaming)
				setColorFilter(ui.onSurfaceVariant)
				setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10))
				background = GradientDrawable().apply {
					cornerRadius = if (getsu) 0f else ui.dp(12).toFloat()
					setColor(ColorUtils.setAlphaComponent(ui.onSurface, 20))
				}
				layoutParams = LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)).apply { marginEnd = ui.dp(14) }
			}
			column.addView(
				LinearLayout(context).apply {
					orientation = LinearLayout.VERTICAL
					setPadding(ui.dp(16), ui.dp(13), ui.dp(16), ui.dp(14))
					background = groupBackground()
					addView(
						LinearLayout(context).apply {
							orientation = LinearLayout.HORIZONTAL
							gravity = Gravity.CENTER_VERTICAL
							addView(streamingTile)
							addView(streamingTitle)
						},
						LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(12) },
					)
					addView(streamingRow, LinearLayout.LayoutParams(-1, -2))
				},
				LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(10) },
			)

			card(
				icon = R.drawable.ic_appearance,
				title = context.getString(R.string.ds_prefs_layout),
				subtitle = state.layoutSummary,
				trailing = ui.text("\u203A", 20f, ui.onSurfaceVariant),
				onClick = { dialog.dismiss(); onLayout() },
			)

			open()
		}
	}

	fun showOptions(
		context: Context,
		menu: android.view.Menu,
		onSelected: (android.view.MenuItem) -> Boolean,
		onDismiss: () -> Unit,
	) {
		with(Sheet(context, context.getString(R.string.options))) {
			for (index in 0 until menu.size()) {
				val item = menu.getItem(index)
				if (!item.isVisible) continue
				card(
					icon = R.drawable.ic_more_horiz,
					drawable = item.icon,
					title = item.title.toString(),
					subtitle = null,
					enabled = item.isEnabled,
					trailing = ui.text(if (item.isChecked) "✓" else "›", 20f, ui.onSurfaceVariant),
				) {
					onSelected(item)
					dialog.dismiss()
				}
			}
			dialog.setOnDismissListener { onDismiss() }
			open()
		}
	}

	internal class Sheet(val context: Context, heading: String) {
		val getsu = org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularLibrary
		val ui = HomeSheetUi(context)
		val dialog = BottomSheetDialog(context)
		val surface = ColorUtils.blendARGB(context.getThemeColor(materialR.attr.colorSurface), ui.onSurface, .045f)
		fun groupBackground() = GradientDrawable().apply {
			cornerRadius = if (getsu) 0f else ui.dp(22).toFloat()
			setColor(surface)
			setStroke(1, ColorUtils.setAlphaComponent(ui.onSurface, 25))
		}
		val column = LinearLayout(context).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(28))
		}
		private val group = LinearLayout(context).apply {
			orientation = LinearLayout.VERTICAL
			background = groupBackground()
			clipToOutline = true
		}

		init {
			column.addView(
				ui.text(heading, 23f, ui.onSurface, bold = true).apply {
					letterSpacing = 0f
					setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(12))
				},
			)
			column.addView(group, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = ui.dp(12) })
		}

		fun card(
			@DrawableRes icon: Int,
			accent: Int = ui.onSurfaceVariant,
			title: String,
			subtitle: String?,
			subtitleColor: Int = ui.onSurfaceVariant,
			trailing: android.view.View?,
			drawable: android.graphics.drawable.Drawable? = null,
			enabled: Boolean = true,
			aboveHeading: Boolean = false,
			onClick: () -> Unit,
		) {
			val tile = ImageView(context).apply {
				if (drawable == null) setImageResource(icon) else setImageDrawable(drawable.mutate())
				setColorFilter(accent)
				setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10))
				background = GradientDrawable().apply {
					cornerRadius = if (getsu) 0f else ui.dp(12).toFloat()
					setColor(ColorUtils.setAlphaComponent(ui.onSurface, 20))
				}
				layoutParams = LinearLayout.LayoutParams(ui.dp(40), ui.dp(40)).apply { marginEnd = ui.dp(14) }
			}
			val row = LinearLayout(context).apply {
				orientation = LinearLayout.HORIZONTAL
				gravity = Gravity.CENTER_VERTICAL
				setPadding(ui.dp(16), ui.dp(13), ui.dp(16), ui.dp(12))
				val highlight = android.util.TypedValue()
				context.theme.resolveAttribute(android.R.attr.selectableItemBackground, highlight, true)
				setBackgroundResource(highlight.resourceId)
				addView(tile)
				addView(ui.titleBlock(title, subtitle, subtitleColor))
				if (trailing != null) addView(trailing)
				isClickable = true
				isFocusable = true
				setOnClickListener { onClick() }
				isEnabled = enabled
				alpha = if (enabled) 1f else .45f
			}
			if (aboveHeading) {
				column.addView(LinearLayout(context).apply {
					background = groupBackground()
					clipToOutline = true
					addView(row, LinearLayout.LayoutParams(-1, -2))
				}, 0, LinearLayout.LayoutParams(-1, -2))
				return
			}
			if (group.childCount > 0) group.addView(android.view.View(context).apply {
				setBackgroundColor(ColorUtils.setAlphaComponent(ui.onSurface, 18))
			}, LinearLayout.LayoutParams(-1, 1).apply { marginStart = ui.dp(70); marginEnd = ui.dp(16) })
			group.addView(row, LinearLayout.LayoutParams(-1, -2))
		}

		fun open() {
			dialog.setContentView(androidx.core.widget.NestedScrollView(context).apply {
				addView(column)
			}, ViewGroup.LayoutParams(-1, -2))
			dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
			dialog.show()
			if (getsu) dialog.findViewById<android.view.View>(materialR.id.design_bottom_sheet)
				?.setBackgroundColor(context.getThemeColor(materialR.attr.colorSurface))
			dialog.findViewById<android.view.View>(materialR.id.design_bottom_sheet)?.backgroundTintList =
				android.content.res.ColorStateList.valueOf(context.getThemeColor(materialR.attr.colorSurface))
		}
	}
}
