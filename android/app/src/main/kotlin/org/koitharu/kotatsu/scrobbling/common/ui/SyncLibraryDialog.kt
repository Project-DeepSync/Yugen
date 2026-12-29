package org.koitharu.kotatsu.scrobbling.common.ui

import androidx.fragment.app.FragmentManager
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService

/** Merged accounts use the same library screen. Only Simkl supplies TV and movies. */
object SyncLibraryDialog {
	fun show(fm: FragmentManager, anime: Boolean = false, novel: Boolean = false, tv: Boolean = false, movies: Boolean = false) {
		TrackerLibraryDialog.show(fm, ScrobblerService.SIMKL.takeIf { tv }, anime, tv, novel, movies)
	}
}
