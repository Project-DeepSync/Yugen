package org.koitharu.kotatsu.core.prefs

import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.Keep
import androidx.annotation.StringRes
import org.koitharu.kotatsu.R

@Keep
enum class NavItem(
	@IdRes val id: Int,
	@StringRes val title: Int,
	@DrawableRes private val defaultIcon: Int,
) {

	COMMUNITY(R.id.nav_community, R.string.nav_community_tab, R.drawable.ic_feed_selector),
	HOME(R.id.nav_home, R.string.home, R.drawable.ic_home_rounded),
	HISTORY(R.id.nav_history, R.string.history, R.drawable.ic_history_selector),
	FAVORITES(R.id.nav_favorites, R.string.favourites, R.drawable.ic_favourites_selector),
	LOCAL(R.id.nav_local, R.string.on_device, R.drawable.ic_storage_selector),
	EXPLORE(R.id.nav_explore, R.string.explore, R.drawable.ic_explore_selector),
	SUGGESTIONS(R.id.nav_suggestions, R.string.suggestions, R.drawable.ic_suggestion_selector),
	FEED(R.id.nav_feed, R.string.feed, R.drawable.ic_feed_selector),
	UPDATED(R.id.nav_updated, R.string.updated, R.drawable.ic_updated_selector),
	BOOKMARKS(R.id.nav_bookmarks, R.string.bookmarks, R.drawable.ic_bookmark_selector),
	;

	/** The icon of the chosen icon set (Settings > Plugins > Icons), or the app's own. */
	@get:DrawableRes
	val icon: Int
		get() = UiPackRuntime.navIconSet?.iconFor(this) ?: defaultIcon

	fun isAvailable(settings: AppSettings): Boolean = when (this) {
		COMMUNITY -> false // Legacy saved layouts migrate to Explore.
		SUGGESTIONS -> settings.isSuggestionsEnabled
		UPDATED, FEED -> settings.isTrackerEnabled
		else -> true
	}
}
