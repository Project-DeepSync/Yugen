package org.koitharu.kotatsu.suggestions.ui

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import org.koitharu.kotatsu.suggestions.domain.SuggestionPager
import org.koitharu.kotatsu.suggestions.domain.TagsBlacklist
import org.koitharu.kotatsu.list.ui.model.LoadingFooter
import org.koitharu.kotatsu.parsers.model.Manga
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.model.isInMode
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.home.ui.model.HomeMode
import org.koitharu.kotatsu.home.ui.model.StreamingKind
import org.koitharu.kotatsu.home.ui.model.ModeOverrideArea
import org.koitharu.kotatsu.home.ui.model.SuggestionsSource
import org.koitharu.kotatsu.core.prefs.observeAsFlow
import org.koitharu.kotatsu.core.util.ext.onFirst
import org.koitharu.kotatsu.list.domain.MangaListMapper
import org.koitharu.kotatsu.list.domain.QuickFilterListener
import org.koitharu.kotatsu.list.ui.MangaListViewModel
import org.koitharu.kotatsu.list.ui.model.EmptyState
import org.koitharu.kotatsu.list.ui.model.LoadingState
import org.koitharu.kotatsu.list.ui.model.toErrorState
import org.koitharu.kotatsu.suggestions.domain.SuggestionRepository
import org.koitharu.kotatsu.suggestions.domain.SuggestionsListQuickFilter
import javax.inject.Inject
import org.koitharu.kotatsu.local.data.LocalStorageChanges
import org.koitharu.kotatsu.local.domain.model.LocalManga
import kotlinx.coroutines.flow.SharedFlow

@HiltViewModel
class SuggestionsViewModel @Inject constructor(
	repository: SuggestionRepository,
	private val prefs: AppSettings,
	private val history: org.koitharu.kotatsu.history.data.HistoryRepository,
	private val favourites: org.koitharu.kotatsu.favourites.domain.FavouritesRepository,
	private val sources: org.koitharu.kotatsu.explore.data.MangaSourcesRepository,
	private val factory: org.koitharu.kotatsu.core.parser.MangaRepository.Factory,
	private val mangaListMapper: MangaListMapper,
	private val quickFilter: SuggestionsListQuickFilter,
	private val suggestionsScheduler: SuggestionsWorker.Scheduler,
	mangaDataRepository: MangaDataRepository,
	@LocalStorageChanges localStorageChanges: SharedFlow<LocalManga?>,
) : MangaListViewModel(prefs, mangaDataRepository, localStorageChanges), QuickFilterListener by quickFilter {

	override val listMode = prefs.observeAsFlow(AppSettings.KEY_LIST_MODE_SUGGESTIONS) { suggestionsListMode }
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, prefs.suggestionsListMode)

	private val genreKey = prefs.suggestionGenreKey()
	private val preferred = MutableStateFlow(prefs.preferredGenres(genreKey))
	val preferredGenres get() = preferred.value
	private val more = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)

	fun loadNext(manual: Boolean = false) { more.tryEmit(manual) }

	fun setGenres(values: Set<String>) {
		prefs.savePreferredGenres(genreKey, values)
		preferred.value = values.toSet()
	}

	val group = MutableStateFlow("All")

	val supportsAniList get() = prefs.homeMode != HomeMode.ANIME || prefs.streamingKind != StreamingKind.TV_MOVIES
	val provider get() = prefs.suggestionsSourceFor(prefs.homeMode)
	val providerScope get() = if (prefs.isModeOverridden(ModeOverrideArea.SUGGESTIONS)) {
		prefs.homeMode.name.lowercase().replaceFirstChar { it.uppercase() }
	} else "All supported modes"

	fun chooseProvider(source: SuggestionsSource) {
		if (!supportsAniList || source == provider) return
		prefs.setSuggestionsSourceFor(prefs.homeMode, source)
		group.value = "All"
		updateSuggestions()
	}

	private data class Page(val items: List<Manga>, val loading: Boolean, val manual: Boolean = false)
	private val pages = combine(
		quickFilter.appliedOptions.combineWithSettings().flatMapLatest { filters ->
			repository.observeAll(0, filters).map { filters to it }
		}.distinctUntilChanged(),
		sources.observeEnabledSources(),
		preferred,
		prefs.observeAsFlow(AppSettings.KEY_SUGGESTIONS_EXCLUDE_NSFW) { isSuggestionsExcludeNsfw },
		prefs.observeAsFlow(AppSettings.KEY_SUGGESTIONS_EXCLUDE_TAGS) { suggestionsTagsBlacklist },
	) { cached, enabled, genres, excludeAdult, excluded ->
		flow {
			val mode = prefs.homeMode
			val kind = prefs.streamingKind
			fun active(items: List<Manga>) = items.filter { it.source.isInMode(mode, kind) }
			val pager = SuggestionPager(
				factory, enabled.map { it.mangaSource }.filter { it.isInMode(mode, kind) },
				cached.first, TagsBlacklist(excluded, .4f), excludeAdult || prefs.isNsfwContentDisabled || prefs.isHomeHideNsfw,
				genres, active(history.getList(0, 100)), active(favourites.getLastManga(100)),
			)
			var items = pager.rank(active(cached.second))
			if (items.isNotEmpty()) emit(Page(items, false))
			var manual = false
			while (pager.hasMore) {
				if (manual || items.isNotEmpty()) more.first { !manual || it }
				emit(Page(items, true))
				val batch = pager.next()
				items = items + batch
				manual = batch.isEmpty() && pager.hasMore
				emit(Page(items, false, manual))
			}
			if (items.isEmpty() && !pager.hasMore) emit(Page(items, false))
		}
	}.flatMapLatest { it }

	override val content = combine(
		pages,
		observeListModeWithTriggers(),
		repository.observeFranchises(),
		group,
	) { page, mode, ids, selected ->
		val franchise = ids.toHashSet()
		val list = page.items.filter {
			selected == "All" || (it.id in franchise) == (selected == "Franchise")
		}.sortedBy { it.id !in franchise }
		// Read here rather than combined in: the query above already re-runs on every filter change, and
		// a second input would render the chips one frame ahead of their results.
		val filters = quickFilter.appliedOptions.value
		when {
			list.isEmpty() && page.loading -> listOf(LoadingState)
			list.isEmpty() && !page.manual -> if (filters.isEmpty()) {
				listOf(
					EmptyState(
						icon = R.drawable.ic_empty_common,
						textPrimary = R.string.nothing_found,
						textSecondary = R.string.text_suggestion_holder,
						actionStringRes = 0,
					),
				)
			} else {
				listOfNotNull(
					quickFilter.filterItem(filters),
					EmptyState(
						icon = R.drawable.ic_empty_common,
						textPrimary = R.string.nothing_found,
						textSecondary = R.string.text_empty_holder_secondary_filtered,
						actionStringRes = 0,
					),
				)
			}

			else -> buildList(list.size + 1) {
				quickFilter.filterItem(filters)?.let(::add)
				for ((related, titles) in list.groupBy { it.id in franchise }) {
					add(org.koitharu.kotatsu.list.ui.model.ListHeader(if (related) "Franchise" else "Similarity"))
					mangaListMapper.toListModelList(this, titles, mode)
				}
				if (page.loading) add(LoadingFooter())
				if (page.manual) add(org.koitharu.kotatsu.list.ui.model.ButtonFooter(R.string.more))
			}
		}
	}.onStart {
		loadingCounter.increment()
	}.onFirst {
		loadingCounter.decrement()
	}.catch {
		emit(listOf(it.toErrorState(canRetry = false)))
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, listOf(LoadingState))

	override fun onRefresh() = updateSuggestions()

	override fun onRetry() = Unit

	fun updateSuggestions() {
		// Loading job, not a plain one: the pull-to-refresh spinner is driven by the loading state.
		launchLoadingJob(Dispatchers.Default) {
			suggestionsScheduler.startNow()
		}
	}
}
