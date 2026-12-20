package org.koitharu.kotatsu.suggestions.ui

import android.os.Bundle
import android.content.res.ColorStateList
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import org.koitharu.kotatsu.core.prefs.UiPackRuntime
import com.google.android.material.R as materialR
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.core.view.MenuProvider
import androidx.fragment.app.viewModels
import com.google.android.material.snackbar.Snackbar
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.ui.list.ListSelectionController
import org.koitharu.kotatsu.core.util.ext.addMenuProvider
import org.koitharu.kotatsu.databinding.FragmentListBinding
import org.koitharu.kotatsu.list.ui.MangaListFragment

class SuggestionsFragment : MangaListFragment() {

	override val viewModel by viewModels<SuggestionsViewModel>()
	// Pull-to-refresh regenerates the suggestions, same as the "Update" menu item.
	override val isSwipeRefreshEnabled = true

	override fun onViewBindingCreated(binding: FragmentListBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		addMenuProvider(SuggestionMenuProvider())
	}

	override fun onFooterButtonClick() = viewModel.loadNext(manual = true)

	override fun onScrolledToEnd() = viewModel.loadNext()

	override fun onRefresh() {
		super.onRefresh()
		showUpdatingSnackbar()
	}

	private fun showUpdatingSnackbar() {
		Snackbar.make(
			requireViewBinding().recyclerView,
			R.string.suggestions_updating,
			Snackbar.LENGTH_LONG,
		).show()
	}

	override fun onCreateActionMode(
		controller: ListSelectionController,
		menuInflater: MenuInflater,
		menu: Menu,
	): Boolean {
		menuInflater.inflate(R.menu.mode_remote, menu)
		return super.onCreateActionMode(controller, menuInflater, menu)
	}

	private fun genreTitle(): String {
		val count = viewModel.preferredGenres.size
		return if (count == 0) getString(R.string.preferred_genres) else getString(R.string.preferred_genres_count, count)
	}

	private fun pickGenres(button: TextView) {
		val ctx = requireContext()
		val dialog = BottomSheetDialog(ctx)
		val colors = ctx.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
		val ink = ctx.getThemeColor(materialR.attr.colorOnSurface)
		val d = resources.displayMetrics.density
		fun dp(n: Int) = (n * d).toInt()
		val picked = viewModel.preferredGenres.toMutableSet()
		val group = ChipGroup(ctx)
		val genres = listOf("Action", "Adventure", "Comedy", "Drama", "Fantasy", "Historical", "Horror",
			"Mecha", "Music", "Mystery", "Psychological", "Romance", "Sci-Fi", "Slice of Life", "Sports",
			"Supernatural", "Thriller", "Isekai", "Martial Arts", "School", "Crime", "Documentary")
		for (genre in (genres + picked).distinct().sorted()) {
			group.addView(Chip(ctx).apply {
				text = genre
				isCheckable = true
				isChecked = genre in picked
				isCheckedIconVisible = false
				shapeAppearanceModel = shapeAppearanceModel.withCornerSize(if (UiPackRuntime.angularLibrary) 4 * d else 20 * d)
				val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
				chipBackgroundColor = ColorStateList(states, intArrayOf(colors, ctx.getThemeColor(materialR.attr.colorSurfaceContainer)))
				setTextColor(ColorStateList(states, intArrayOf(ctx.getThemeColor(materialR.attr.colorOnPrimary), ink)))
				setOnCheckedChangeListener { _, checked -> if (checked) picked.add(genre) else picked.remove(genre) }
			})
		}
		val content = LinearLayout(ctx).apply {
			orientation = LinearLayout.VERTICAL
			setPadding(dp(20), dp(20), dp(20), dp(24))
			addView(TextView(ctx).apply {
				setText(R.string.preferred_genres)
				textSize = 23f
				setTextColor(ink)
				setTypeface(typeface, android.graphics.Typeface.BOLD)
			})
			addView(TextView(ctx).apply {
				setText(R.string.preferred_genres_help)
				setPadding(0, dp(8), 0, dp(14))
				setTextColor(ctx.getThemeColor(materialR.attr.colorOnSurfaceVariant))
			})
			addView(group)
			addView(MaterialButton(ctx).apply {
				setText(R.string.apply)
				setOnClickListener {
					viewModel.setGenres(picked)
					button.text = genreTitle()
					dialog.dismiss()
				}
			}, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
		}
		dialog.setContentView(NestedScrollView(ctx).apply { addView(content) })
		dialog.show()
	}

	private inner class SuggestionMenuProvider : MenuProvider {

		override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
			menuInflater.inflate(R.menu.opt_suggestions, menu)
			val groups = menu.addSubMenu("Recommendation type")
			for (label in listOf("All", "Franchise", "Similarity")) {
				groups.add(label).apply {
					isCheckable = true
					isChecked = viewModel.group.value == label
					setOnMenuItemClickListener {
						viewModel.group.value = label
						requireActivity().invalidateOptionsMenu()
						true
					}
				}
			}
			val ctx = requireContext()
			val d = resources.displayMetrics.density
			menu.findItem(R.id.action_preferred_genres).actionView = TextView(ctx).apply {
				id = R.id.action_preferred_genres
				text = genreTitle()
				gravity = android.view.Gravity.CENTER
				isFocusable = true
				setSingleLine()
				ellipsize = android.text.TextUtils.TruncateAt.END
				maxWidth = (resources.displayMetrics.widthPixels * 0.55f).toInt()
				setPaddingRelative((16*d).toInt(), 0, (14*d).toInt(), 0)
				compoundDrawablePadding = (8*d).toInt()
				val tint = ctx.getThemeColor(R.attr.colorTopBarIcon)
				setTextColor(tint)
				val icon = ctx.getDrawable(R.drawable.ic_tune)?.mutate()?.apply {
					setTint(tint)
					setBounds(0, 0, (18*d).toInt(), (18*d).toInt())
				}
				setCompoundDrawablesRelative(icon, null, null, null)
				setOnClickListener { pickGenres(this) }
			}
		}

		override fun onPrepareMenu(menu: Menu) {
			super.onPrepareMenu(menu)
			menu.findItem(R.id.action_settings_suggestions)?.isVisible =
				menu.findItem(R.id.action_settings) == null
		}

		override fun onMenuItemSelected(menuItem: MenuItem): Boolean = when (menuItem.itemId) {
			R.id.action_update -> {
				viewModel.updateSuggestions()
				showUpdatingSnackbar()
				true
			}

			R.id.action_settings_suggestions -> {
				router.openSuggestionsSettings()
				true
			}

			else -> false
		}
	}
}
