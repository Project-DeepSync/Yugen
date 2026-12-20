package org.koitharu.kotatsu.suggestions.ui

import android.os.Bundle
import androidx.core.view.updateLayoutParams
import org.koitharu.kotatsu.core.ui.FragmentContainerActivity
import org.koitharu.kotatsu.core.ui.widgets.libraryHeaderGradient

class SuggestionsActivity : FragmentContainerActivity(SuggestionsFragment::class.java) {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		appBar.background = libraryHeaderGradient(this)
		appBar.stateListAnimator = null
		appBar.elevation = 0f
		viewBinding.collapsingToolbarLayout?.apply {
			isTitleEnabled = false
			updateLayoutParams { height = android.view.ViewGroup.LayoutParams.WRAP_CONTENT }
		}
		supportActionBar?.setDisplayShowTitleEnabled(false)
	}
}
