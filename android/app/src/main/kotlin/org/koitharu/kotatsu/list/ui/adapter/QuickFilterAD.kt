package org.koitharu.kotatsu.list.ui.adapter

import androidx.core.view.isVisible
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import org.koitharu.kotatsu.core.ui.widgets.ChipsView
import org.koitharu.kotatsu.databinding.ItemQuickFilterBinding
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.list.ui.model.ExtensionFilter
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.list.ui.model.QuickFilter

fun quickFilterAD(
	listener: QuickFilterClickListener,
	libraryFilters: Boolean = false,
) = adapterDelegateViewBinding<QuickFilter, ListModel, ItemQuickFilterBinding>(
	{ layoutInflater, parent -> ItemQuickFilterBinding.inflate(layoutInflater, parent, false) }
) {

	binding.configureFilters(listener, libraryFilters)
	if (libraryFilters && listener is MangaListListener) {
		binding.chipsTags.plainFilters = true
		binding.chipsTags.setPadding(0, 0, 0, 0)
		binding.historySort.apply {
			isVisible = true
			setOnClickListener(listener::onFilterClick)
		}
	}

	bind {
		binding.chipsTags.setChips(item.items)
	}
}

internal fun ItemQuickFilterBinding.configureFilters(listener: QuickFilterClickListener, libraryFilters: Boolean) {
	if (libraryFilters) {
		val d = root.resources.displayMetrics.density
		chipsTags.libraryPills = true
		chipsTags.chipSpacingHorizontal = (8 * d).toInt()
		chipsTags.setPadding(0, (4 * d).toInt(), 0, (9 * d).toInt())
	}

	chipsTags.onChipClickListener = ChipsView.OnChipClickListener { chip, data ->
		when (data) {
			is ListFilterOption -> listener.onFilterOptionClick(data)
			is ExtensionFilter -> ExtensionFilterPopup.show(chip, data, listener)
		}
	}
}
