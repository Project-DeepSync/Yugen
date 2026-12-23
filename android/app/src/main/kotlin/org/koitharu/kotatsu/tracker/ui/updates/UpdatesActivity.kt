package org.koitharu.kotatsu.tracker.ui.updates

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.ViewGroup
import android.content.res.ColorStateList
import com.google.android.material.button.MaterialButton
import org.koitharu.kotatsu.core.prefs.UiPackRuntime
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.MenuProvider
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.commit
import androidx.lifecycle.ViewModelProvider
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.FragmentContainerActivity
import org.koitharu.kotatsu.tracker.ui.feed.FeedFragment
import org.koitharu.kotatsu.tracker.ui.feed.FeedViewModel

/** The Feed page: opened by the Home bell, tap to switch destinations, hold to choose. */
class UpdatesActivity : FragmentContainerActivity(FeedFragment::class.java) {

	private var airing = false

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		airing = savedInstanceState?.getBoolean(KEY_AIRING) == true
		supportActionBar?.setDisplayShowTitleEnabled(false)
		viewBinding.collapsingToolbarLayout?.let {
			it.isTitleEnabled = false
			it.updateLayoutParams { height = ViewGroup.LayoutParams.WRAP_CONTENT }
		}
		val toolbar = findViewById<Toolbar>(R.id.toolbar)
		val pill = layoutInflater.inflate(R.layout.view_updates_switch, toolbar, false) as MaterialButton
		val density = resources.displayMetrics.density
		val accent = getThemeColor(androidx.appcompat.R.attr.colorPrimary)
		val getsu = UiPackRuntime.angularLibrary
		val surface = getThemeColor(com.google.android.material.R.attr.colorSurface)
		val dark = androidx.core.graphics.ColorUtils.calculateLuminance(surface) < .5
		val ink = surface
		viewBinding.root.setBackgroundColor(ink)
		appBar.setBackgroundColor(ink)
		toolbar.setBackgroundColor(ink)
		pill.iconTint = ColorStateList.valueOf(accent)
		pill.setTextColor(accent)
		pill.strokeColor = ColorStateList.valueOf(androidx.core.graphics.ColorUtils.setAlphaComponent(accent, 100))
		if (getsu || !dark) {
			pill.cornerRadius = ((if (getsu) 4 else 24) * density).toInt()
			pill.backgroundTintList = ColorStateList.valueOf(if (getsu) getThemeColor(com.google.android.material.R.attr.colorSurfaceContainer) else 0x10252A38)
		}
		fun showSchedule(value: Boolean) {
			select(value)
			pill.setText(if (airing) R.string.updates else R.string.airing)
		}
		showSchedule(airing)
		pill.setOnClickListener { showSchedule(!airing) }
		pill.setOnLongClickListener {
			PopupMenu(this, pill).apply {
				menu.add(0, 0, 0, R.string.updates)
				menu.add(0, 1, 1, R.string.airing)
				menu.setGroupCheckable(0, true, true)
				menu.findItem(if (airing) 1 else 0).isChecked = true
				setOnMenuItemClickListener { item -> showSchedule(item.itemId == 1); true }
			}.show()
			true
		}
		toolbar.addView(pill)
		addMenuProvider(object : MenuProvider {
			override fun onCreateMenu(menu: Menu, menuInflater: android.view.MenuInflater) {
				if (airing) return
				menu.add("Failed updates").setIcon(R.drawable.ic_sync).setOnMenuItemClickListener {
					val feed = supportFragmentManager.findFragmentById(R.id.container) as? FeedFragment
					if (feed != null) ViewModelProvider(feed)[FeedViewModel::class.java].showFailures(this@UpdatesActivity)
					true
				}
				val search = SearchView(this@UpdatesActivity)
				search.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
					override fun onQueryTextSubmit(query: String?) = true
					override fun onQueryTextChange(newText: String?): Boolean {
						val feed = supportFragmentManager.findFragmentById(R.id.container) as? FeedFragment ?: return false
						ViewModelProvider(feed)[FeedViewModel::class.java].query.value = newText.orEmpty()
						return true
					}
				})
				menu.add(android.R.string.search_go).setIcon(androidx.appcompat.R.drawable.abc_ic_search_api_material)
					.setActionView(search)
					.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS or MenuItem.SHOW_AS_ACTION_COLLAPSE_ACTION_VIEW)
			}

			override fun onMenuItemSelected(menuItem: MenuItem) = false
		})
	}

	override fun onSaveInstanceState(outState: Bundle) {
		super.onSaveInstanceState(outState)
		outState.putBoolean(KEY_AIRING, airing)
	}


	private fun select(value: Boolean) {
		if (value == airing) return
		airing = value
		supportFragmentManager.commit {
			setReorderingAllowed(true)
			replace(R.id.container, if (value) AiringFragment::class.java else FeedFragment::class.java, null)
		}
		invalidateMenu()
	}

	private companion object {
		const val KEY_AIRING = "airing"
	}
}
