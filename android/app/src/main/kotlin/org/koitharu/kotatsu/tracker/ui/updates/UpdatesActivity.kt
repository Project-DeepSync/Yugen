package org.koitharu.kotatsu.tracker.ui.updates

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.TextView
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

/** The Feed page: opened by the Home bell, switching between Updates and Airing from the title dropdown. */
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
		val pill = TextView(this).apply {
			setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium)
			setPadding(24, 16, 24, 16)
			text = label()
			setOnClickListener { anchor ->
				PopupMenu(context, anchor).apply {
					menu.add(0, 0, 0, R.string.updates)
					menu.add(0, 1, 1, R.string.airing)
					setOnMenuItemClickListener { item ->
						select(item.itemId == 1)
						text = label()
						true
					}
				}.show()
			}
		}
		findViewById<Toolbar>(R.id.toolbar).addView(pill)
		addMenuProvider(object : MenuProvider {
			override fun onCreateMenu(menu: Menu, menuInflater: android.view.MenuInflater) {
				if (airing) return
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

	private fun label() = getString(if (airing) R.string.airing else R.string.updates) + "  \u25BE"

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
