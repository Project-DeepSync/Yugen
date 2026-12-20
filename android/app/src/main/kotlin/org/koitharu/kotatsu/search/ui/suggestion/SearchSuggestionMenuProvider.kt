package org.koitharu.kotatsu.search.ui.suggestion

import android.content.Context
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.core.view.MenuProvider
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.dialog.buildAlertDialog
import org.koitharu.kotatsu.core.util.ext.getThemeColor

class SearchSuggestionMenuProvider(
	private val context: Context,
	private val viewModel: SearchSuggestionViewModel,
	private val onSearchPreferences: (() -> Unit) -> Unit,
) : MenuProvider {

	override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
		menuInflater.inflate(R.menu.opt_search_suggestion, menu)
		val accent = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
		menu.findItem(R.id.action_search_preferences).icon =
			context.getDrawable(R.drawable.ic_tune)?.mutate()?.apply { setTint(accent) }
	}

	override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
		if (menuItem.itemId != R.id.action_search_preferences) return false
		onSearchPreferences(::clearSearchHistory)
		return true
	}

	private fun clearSearchHistory() {
		buildAlertDialog(context, isCentered = true) {
			setTitle(R.string.clear_search_history)
			setIcon(R.drawable.ic_clear_all)
			setCancelable(true)
			setMessage(R.string.text_clear_search_history_prompt)
			setNegativeButton(android.R.string.cancel, null)
			setPositiveButton(R.string.clear) { _, _ -> viewModel.clearSearchHistory() }
		}.show()
	}
}
