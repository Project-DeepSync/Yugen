package org.koitharu.kotatsu.list.domain

import kotlinx.coroutines.flow.*
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.observeAsFlow
import javax.inject.Inject
import org.koitharu.kotatsu.core.db.entity.toManga
import org.koitharu.kotatsu.favourites.domain.duplicateKey
import org.koitharu.kotatsu.favourites.domain.toTitleKey
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.home.ui.model.HomeMode

class HiddenLibrary(private val ids: Set<Long>, private val keys: Set<String>) {
	operator fun contains(item: Manga) = item.id in ids || (keys.isNotEmpty() && item.duplicateKey() in keys)
	fun matches(mode: HomeMode, title: String) = keys.isNotEmpty() && mode.name + "|" + title.toTitleKey() in keys
}

class LibraryVisibility @Inject constructor(private val settings: AppSettings, @org.koitharu.kotatsu.privacy.ActiveLibrary db: MangaDatabase) {
	val hidden = settings.observeAsFlow("hide_library_titles") { hideLibraryTitles }.flatMapLatest {
		if (it) db.getFavouritesDao().observeLibraryTitles().map { rows ->
			HiddenLibrary(rows.mapTo(hashSetOf()) { it.id }, rows.mapNotNullTo(hashSetOf()) {
				it.toManga(emptySet(), null).duplicateKey()
			})
		}.flowOn(kotlinx.coroutines.Dispatchers.Default)
		else flowOf(HiddenLibrary(emptySet(), emptySet()))
	}
	val count = MutableStateFlow(0)
	val enabled get() = settings.hideLibraryTitles
	fun label() = if (settings.hideLibraryTitles) "Show library titles (${count.value} hidden)" else "Hide library titles"
	fun toggle() { settings.hideLibraryTitles = !settings.hideLibraryTitles }
}
