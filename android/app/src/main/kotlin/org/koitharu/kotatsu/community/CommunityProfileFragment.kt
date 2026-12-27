package org.koitharu.kotatsu.community

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.reader.ui.epub.CommunityAccountPage
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.DropSauceTheme

class CommunityProfileFragment : BaseComposeSettingsFragment(R.string.yugen_community_profile) {
	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) =
		ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent { DropSauceTheme { CommunityAccountPage() } }
		}
}
