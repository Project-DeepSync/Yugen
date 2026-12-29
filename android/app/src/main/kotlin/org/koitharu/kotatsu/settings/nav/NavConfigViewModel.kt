package org.koitharu.kotatsu.settings.nav

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.NavItem
import org.koitharu.kotatsu.core.ui.BaseViewModel
import org.koitharu.kotatsu.core.ui.util.ActivityRecreationHandle
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.main.ui.MainActivity
import org.koitharu.kotatsu.main.ui.MainNavigationDelegate
import org.koitharu.kotatsu.parsers.util.move
import org.koitharu.kotatsu.settings.nav.model.NavItemAddModel
import org.koitharu.kotatsu.settings.nav.model.NavItemConfigModel
import javax.inject.Inject

@HiltViewModel
class NavConfigViewModel @Inject constructor(
	private val settings: AppSettings,
	private val activityRecreationHandle: ActivityRecreationHandle,
) : BaseViewModel() {

	val modern = settings.usesCommunityDock
	private val middle = modern && (!settings.dockStyle.floating || (settings.showContinueStrip &&
		settings.continueStripStyle.integrated && settings.continueStripStyle != org.koitharu.kotatsu.core.prefs.ContinueStyle.DUAL))
	private val reserved = if (!modern) -1 else if (middle) 2 else 4
	private val items = MutableStateFlow(settings.mainNavItems)

	val content: StateFlow<List<ListModel>> = items.map { snapshot ->
		buildList(snapshot.size + 1) {
			snapshot.mapTo(this) {
				NavItemConfigModel(it, if (modern && it == NavItem.EXPLORE) R.string.nav_explore_required else getUnavailabilityHint(it), modern)
			}
			if (modern) {
				add(reserved, NavItemConfigModel(NavItem.COMMUNITY, if (middle) R.string.nav_fixed_center else R.string.nav_fixed_side, true))
			} else if (size < NavItem.entries.size - 4) {
				add(NavItemAddModel(size < MainNavigationDelegate.MAX_ITEM_COUNT))
			}
		}
	}.stateIn(
		viewModelScope + Dispatchers.Default,
		SharingStarted.WhileSubscribed(5000),
		emptyList(),
	)

	private var commitJob: Job? = null

	val availableItems
		get() = items.value.let { snapshot ->
			NavItem.entries.filterNot { x -> x in snapshot || x == NavItem.COMMUNITY || x == NavItem.FEED || x == NavItem.UPDATED || x == NavItem.SUGGESTIONS }
		}

	fun reorder(fromPos: Int, toPos: Int) {
		if (fromPos == reserved || toPos == reserved) return
		fun index(pos: Int) = if (modern && pos > reserved) pos - 1 else pos
		items.value = items.value.toMutableList().apply {
			move(index(fromPos), index(toPos))
			commit(this)
		}
	}

	fun replaceItem(old: NavItem, replacement: NavItem) {
		if (!modern || old == NavItem.EXPLORE || old !in items.value || replacement !in availableItems) return
		items.value = items.value.map { if (it == old) replacement else it }.also { commit(it) }
	}

	fun addItem(item: NavItem) {
		items.value = items.value.plus(item).also {
			commit(it)
		}
	}

	fun removeItem(item: NavItem) {
		val newList = items.value.toMutableList()
		newList.remove(item)
		if (newList.isEmpty()) {
			newList.add(NavItem.EXPLORE)
		}
		items.value = newList
		commit(newList)
	}

	private fun commit(value: List<NavItem>) {
		val prevJob = commitJob
		commitJob = launchJob {
			prevJob?.cancelAndJoin()
			delay(500)
			settings.mainNavItems = value
			activityRecreationHandle.recreate(MainActivity::class.java)
		}
	}

	private fun getUnavailabilityHint(item: NavItem) = if (item.isAvailable(settings)) {
		0
	} else when (item) {
		NavItem.FEED -> R.string.check_for_new_chapters_disabled
		NavItem.SUGGESTIONS -> R.string.suggestions_unavailable_text
		else -> 0
	}
}
