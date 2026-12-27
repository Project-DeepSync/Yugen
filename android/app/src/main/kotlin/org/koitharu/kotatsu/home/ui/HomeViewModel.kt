package org.koitharu.kotatsu.home.ui

import org.koitharu.kotatsu.favourites.domain.matchesMode
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.koitharu.kotatsu.core.model.isInMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.TABLE_HISTORY
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.observeAsFlow
import org.koitharu.kotatsu.core.ui.BaseViewModel
import org.koitharu.kotatsu.core.util.ext.MutableEventFlow
import org.koitharu.kotatsu.core.util.ext.call
import org.koitharu.kotatsu.explore.data.MangaSourcesRepository
import org.koitharu.kotatsu.explore.domain.ExploreRepository
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.core.model.contentMode
import org.koitharu.kotatsu.anime.mappedPreview
import org.koitharu.kotatsu.core.model.isTvMoviesSource
import org.koitharu.kotatsu.core.model.isInStreamingKind
import org.koitharu.kotatsu.core.model.isNsfw
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.home.ui.model.HeroItem
import org.koitharu.kotatsu.home.ui.model.HomeBannerStyle
import org.koitharu.kotatsu.home.ui.model.HomeConfig
import org.koitharu.kotatsu.home.ui.model.HomeMetadata
import org.koitharu.kotatsu.home.ui.model.HomeMode
import org.koitharu.kotatsu.home.ui.model.StreamingKind
import org.koitharu.kotatsu.home.ui.model.HomePoster
import org.koitharu.kotatsu.home.ui.model.HomeRow
import org.koitharu.kotatsu.home.ui.model.HomeCarousel
import org.koitharu.kotatsu.home.ui.model.HomeRowKind
import org.koitharu.kotatsu.home.ui.model.HomeSectionState
import org.koitharu.kotatsu.home.ui.model.HomeUiState
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.list.domain.ListSortOrder
import org.koitharu.kotatsu.list.domain.MangaListMapper
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.scrobbling.anilist.data.AniListRepository
import org.koitharu.kotatsu.scrobbling.common.domain.LinkTrackerEntryUseCase
import org.koitharu.kotatsu.scrobbling.common.domain.Scrobbler
import org.koitharu.kotatsu.scrobbling.common.domain.TrackerSynchronizer
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import org.koitharu.kotatsu.scrobbling.common.domain.model.TrackerReadingEntry
import org.koitharu.kotatsu.suggestions.ui.SuggestionsWorker
import org.koitharu.kotatsu.tracker.domain.TrackingRepository
import org.koitharu.kotatsu.tracker.ui.feed.model.FeedItem
import org.koitharu.kotatsu.tracker.work.TrackWorker
import javax.inject.Inject

/**
 * Drives the Home screen:
 *  - hero: the first few trending titles, shown as the tilted-panel collage
 *  - "Continue on AniList / MyAnimeList / MangaBaka": what each signed-in account is reading
 *  - "Continue reading" from local history, only when no tracker is signed in
 *  - new chapters from the local tracker, Recently released, Trending, Popular
 *
 * Every block loads independently, so a slow source never holds up the rest.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(

    private val settings: AppSettings,
	@org.koitharu.kotatsu.privacy.ActiveLibrary private val db: MangaDatabase,
	private val scrobblers: Set<@JvmSuppressWildcards Scrobbler>,
	private val trackingRepository: TrackingRepository,
	private val trackScheduler: TrackWorker.Scheduler,
	private val mangaListMapper: MangaListMapper,
	private val historyRepository: HistoryRepository,
	private val mangaRepositoryFactory: MangaRepository.Factory,
	private val suggestionsScheduler: SuggestionsWorker.Scheduler,
	private val exploreRepository: ExploreRepository,
	private val sourcesRepository: MangaSourcesRepository,
	private val animeExtensions: org.koitharu.kotatsu.anime.AnimeExtensionManager,
	private val aniListRepository: AniListRepository,
	private val trackerSynchronizer: TrackerSynchronizer,
	private val linkTrackerEntry: LinkTrackerEntryUseCase,
	private val favouritesRepository: FavouritesRepository,
	private val metadataRepository: org.koitharu.kotatsu.metadata.MetadataRepository,
	private val metadataOpener: org.koitharu.kotatsu.metadata.MetadataOpener,
) : BaseViewModel() {

	val onOpenManga = MutableEventFlow<Manga>()

	/** A title that no source could match by name: open the global search for it instead. */
	val onSearchFallback = MutableEventFlow<String>()

	/** A tracker title no source matched by name: let the user pick the source and search inside it. */
	val onChooseSource = MutableEventFlow<SourceRequest>()

	data class SourceRequest(val query: String, val mode: HomeMode, val metaKey: String?)

	/** True when covers and info come from the tracker, so a tracker title opens its page before any source is found. */
	val opensTrackerFirst: Boolean
		get() = settings.isMetadataFromTracker

	private val config: StateFlow<HomeConfig> = homeConfigFlow()
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, readConfig())

	/** Bumped by pull-to-refresh so every remote block re-queries. */
	private val refreshTick = MutableStateFlow(0)

	val uiState: StateFlow<HomeUiState> = config
		.map { it.mode to it.streamingKind }
		.distinctUntilChanged()
		.flatMapLatest { (mode, _) ->
			if (mode != HomeMode.ANIME) homeRows() else {
				combine(animeExtensions.sourcePackages, animeExtensions.tvMovies) { owners, tv -> owners to tv }
					.distinctUntilChanged().flatMapLatest { homeRows() }
			}
		}
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, HomeUiState())

	/** Every block starts with a placeholder: one slow block must not keep the whole page blank. */
	private fun homeRows(): Flow<HomeUiState> = combine(
		updatesRow().onStart { emit(emptyRow("updates", HomeRowKind.UPDATES, R.string.home_new_chapters_row)) },
		trackerRows().onStart { emit(emptyList()) },
		localContinueRow().onStart { emit(emptyRow("local", HomeRowKind.LOCAL, R.string.home_continue_reading)) },
		trendingFlow().onStart { emit(HomeSectionState.Loading) },
		listRow("recent", HomeRowKind.RECENT, R.string.home_recently_released, org.koitharu.kotatsu.metadata.MetaList.RECENT) {
			exploreRepository.getRecentlyReleased(ROW_SIZE, query = config.value.query)
		},
		listRow("popular", HomeRowKind.POPULAR, R.string.home_popular, org.koitharu.kotatsu.metadata.MetaList.POPULAR) {
			exploreRepository.getPopular(ROW_SIZE, query = config.value.query)
		},
		config,
		favouriteRows().onStart { emit(emptyList()) },
	) { values ->
		@Suppress("UNCHECKED_CAST")
		val updates = values[0] as HomeRow
		@Suppress("UNCHECKED_CAST")
		val tracker = values[1] as List<HomeRow>
		val local = values[2] as HomeRow
		@Suppress("UNCHECKED_CAST")
		val trending = values[3] as HomeSectionState<HeroItem>
		val recent = values[4] as HomeRow
		val popular = values[5] as HomeRow
		val cfg = values[6] as HomeConfig
		@Suppress("UNCHECKED_CAST")
		val favourites = values[7] as List<HomeRow>

		val bannerOn = cfg.shows(HomeCarousel.BANNER)
		// Remember what the banner shows so the Home layout preview can draw it with the same covers
		if (!settings.inPrivateSpace && trending is HomeSectionState.Content) saveHeroSnapshot(trending.items.take(HERO_SIZE))
		val rawHero: HomeSectionState<HeroItem> = when {
			!bannerOn -> HomeSectionState.Hidden
			trending is HomeSectionState.Content -> HomeSectionState.Content(trending.items.take(HERO_SIZE))
			else -> fallbackBanner(popular, recent) ?: trending
		}
		val hero = if (cfg.hideNsfw && rawHero is HomeSectionState.Content) {
			val safe = rawHero.items.filterNot { it.manga?.unsafeOnHome() == true }
			if (safe.isEmpty()) HomeSectionState.Hidden else HomeSectionState.Content(safe)
		} else rawHero
		val trendingRow = HomeRow(
			id = "trending",
			kind = HomeRowKind.TRENDING,
			titleRes = R.string.trending,
			state = when (trending) {
				// The hero already shows the first few; the row carries on from there.
				is HomeSectionState.Content -> trending.items.drop(if (bannerOn) HERO_SIZE else 0).ifEmpty { trending.items }
					.map { it.toPoster() }
					.let { HomeSectionState.Content(it) }

				HomeSectionState.Loading -> HomeSectionState.Loading
				else -> HomeSectionState.Hidden
			},
		)
		HomeUiState(
			config = cfg,
			hero = hero,
			rows = buildList {
				add(continueShelf(local, tracker, cfg))
                add(updates)
				addAll(tracker)
				addAll(favourites)
				
				add(recent)
				add(trendingRow)
				add(popular)
			}.map { row ->
				val content = row.state as? HomeSectionState.Content ?: return@map row
				if (!cfg.hideNsfw) return@map row
				val safe = content.items.filterNot { it.manga?.unsafeOnHome() == true || it.trackerEntry?.adult == true }
				row.copy(state = if (safe.isEmpty()) HomeSectionState.Hidden else HomeSectionState.Content(safe))
			}.filter { it.state !is HomeSectionState.Hidden }
				// Carousels switched off in Yugen preferences > Home layout
				.filter { row -> HomeCarousel.forRowId(row.id)?.let(cfg::shows) ?: true },
		)
	}

	// ---- Settings the user can change on Home -------------------------------------------------

	fun setMode(mode: HomeMode, kind: StreamingKind? = null) {
        if (mode == HomeMode.ANIME && kind != null) settings.streamingKind = kind
		if (settings.homeMode != mode) settings.homeMode = mode
	}

	private var lastSnapshotKeys: List<String> = emptyList()

	private fun saveHeroSnapshot(items: List<HeroItem>) {
		val keys = items.map { it.key }
		if (keys == lastSnapshotKeys) return
		lastSnapshotKeys = keys
		settings.homeHeroSnapshot = org.koitharu.kotatsu.home.ui.model.HeroSnapshot.encode(items)
	}

	fun setBannerStyle(style: HomeBannerStyle) {
		settings.homeBannerStyle = style
	}

	fun setBannerAutoRotate(enabled: Boolean) {
		settings.isHomeBannerAutoRotate = enabled
	}

	fun setCarouselEnabled(carousel: HomeCarousel, enabled: Boolean) {
		val hidden = settings.homeHiddenCarousels
		settings.homeHiddenCarousels = if (enabled) hidden - carousel.key else hidden + carousel.key
	}

	fun streamingDefault(): StreamingKind? = settings.streamingDefault

	fun setStreamingDefault(kind: StreamingKind?) {
		settings.streamingDefault = kind
	}

	fun isIncognito(): Boolean = settings.isIncognitoModeEnabled

	fun setIncognito(enabled: Boolean) {
		settings.isIncognitoModeEnabled = enabled
	}

	fun customCarouselCategories(): Set<Long> = settings.homeFavCategories

	fun setCustomCarouselCategories(ids: Set<Long>) {
		settings.homeFavCategories = ids
	}

	suspend fun favouriteCategories() = favouritesRepository.observeCategories().first()

	fun setMetadata(metadata: HomeMetadata) {
		settings.homeMetadata = metadata
	}

	fun supportsProvider(provider: HomeMetadata, mode: HomeMode) = metadataRepository.supports(provider, mode)

	fun currentProvider() = settings.homeMetadataProvider

	fun setProvider(provider: HomeMetadata) {
		// Picking a tracker means Home should show it, so the source catalogue steps aside
		settings.homeMetadataProvider = provider
		settings.isHomeSourceCatalogue = false
	}

	fun setSourceCatalogue(enabled: Boolean) {
		settings.isHomeSourceCatalogue = enabled
	}

	fun isMetadataFromTracker() = settings.isMetadataFromTracker

	/** Covers and info on a title's page: the tracker's (true) or the source's (false). */
	fun setMetadataFromTracker(enabled: Boolean) {
		settings.isMetadataFromTracker = enabled
	}

	/**
	 * A poster linked to a manga in the library. If that manga is no longer stored (a tracker entry synced
	 * from elsewhere, a cleared library) there is nothing to open by id, so fall back to finding it by name
	 * instead of landing on an empty details page.
	 */
	fun openStored(mangaId: Long, entry: TrackerReadingEntry?, names: List<String>) {
		launchLoadingJob(Dispatchers.Default) {
			val stored = metadataOpener.findStored(mangaId)
			when {
				stored != null && (entry?.isAnime != true || stored.source.isInMode(HomeMode.ANIME,
					if (entry.isTvShow) StreamingKind.TV_MOVIES else StreamingKind.ANIME)) -> onOpenManga.call(stored)
				entry != null -> openTrackerEntry(entry)
				names.isNotEmpty() -> openByNames(names)
			}
		}
	}

	fun setSources(names: Set<String>) {
		settings.setHomeSources(settings.homeMode, names)
	}

	/** NSFW mode on shows everything; off hides 18+ sources (mixed sources stay) everywhere in the app. */
	fun isNsfwMode(): Boolean = !settings.isNsfwContentDisabled

	fun setNsfwMode(enabled: Boolean) {
		settings.contentFilter = when {
			enabled -> org.koitharu.kotatsu.core.model.ContentWarning.NSFW
			settings.contentFilter == org.koitharu.kotatsu.core.model.ContentWarning.NSFW ->
				org.koitharu.kotatsu.core.model.ContentWarning.MIXED
			else -> settings.contentFilter
		}
	}

	fun setFilters(include: Set<String>, exclude: Set<String>, hideNsfw: Boolean) {
		settings.homeGenresInclude = include
		settings.homeGenresExclude = exclude
		settings.isHomeHideNsfw = hideNsfw
	}

	/** Sources for the picker, in the mode Home is showing. */
	suspend fun sourcesForPicker() = exploreRepository.getEnabledSources(config.value.mode)

	/**
	 * Opens a title that only has names (an AniList entry or trending title): finds it in the sources
	 * by any of them, and falls back to the global search if nothing is close enough.
	 */
	/**
	 * Opens a title from a tracker's own list: finds it in the sources, then ties that copy to the
	 * tracker entry and brings local progress up to the tracker's before showing it.
	 */
	fun isTrackerConnected(service: ScrobblerService): Boolean =
		scrobblers.any { it.scrobblerService == service && it.isEnabled }

	fun activeTrackerAvatarUrl(cfg: HomeConfig): Flow<String?> = flow {
		val preferred = if (cfg.mode == HomeMode.ANIME && cfg.isTvMovies) {
			ScrobblerService.SIMKL
		} else {
			ScrobblerService.ANILIST
		}
		val active = scrobblers.firstOrNull { it.scrobblerService == preferred && it.isEnabled }
			?: scrobblers.firstOrNull { it.isEnabled }
		if (active == null) {
			emit(null)
			return@flow
		}
		active.user.collect { emit(it.avatar?.takeIf(String::isNotBlank)) }
	}.catch { emit(null) }

	fun openTrackerEntry(entry: TrackerReadingEntry) {
		launchLoadingJob(Dispatchers.Default) {
			val names = (listOf(entry.title) + entry.altTitles).distinct()
			val mode = when {
				entry.isAnime -> HomeMode.ANIME
				entry.isNovel -> HomeMode.NOVEL
				else -> HomeMode.MANGA
			}
			// What is already in the library wins, then the sources; only then ask which source to use.
			val kind = if (entry.isTvShow) StreamingKind.TV_MOVIES else StreamingKind.ANIME
			val found = metadataOpener.findInLibrary(names, mode, kind) ?: exploreRepository.findBestSourceMatch(names, mode, kind)
			if (found == null) {
				onChooseSource.call(SourceRequest(names.first(), mode, null))
			} else {
				linkTrackerEntry(found, entry)
				onOpenManga.call(found)
			}
		}
	}

	/**
	 * Opens a tracker title: the source the user paired with it before, else the best name match among the
	 * enabled sources (remembered for next time), else the source chooser so they can pick one themselves.
	 */
	fun openMeta(ref: org.koitharu.kotatsu.metadata.MetaRef, names: List<String>, title: String) {
		launchLoadingJob(Dispatchers.Default) {
			when (val result = metadataOpener.resolve(ref, names, title)) {
				is org.koitharu.kotatsu.metadata.MetaOpenResult.Open -> onOpenManga.call(result.manga)
				is org.koitharu.kotatsu.metadata.MetaOpenResult.ChooseSource -> onChooseSource.call(
					SourceRequest(result.query, ref.mode, org.koitharu.kotatsu.metadata.MetadataLinks.key(ref)),
				)
			}
		}
	}

	fun openByNames(names: List<String>) {
		launchLoadingJob(Dispatchers.Default) {
			val mode = config.value.mode
			val found = metadataOpener.findInLibrary(names, mode) ?: exploreRepository.findBestSourceMatch(names, mode)
			if (found != null) {
				onOpenManga.call(found)
			} else {
				onChooseSource.call(SourceRequest(names.first(), mode, null))
			}
		}
	}

	private fun readConfig(): HomeConfig {
		val mode = settings.homeMode
		val kind = settings.streamingKind
		val metadata = settings.homeMetadata
		return HomeConfig(
			mode = mode,
			// TV & Movies has no AniList / MAL metadata: it uses Simkl, unless the source catalogue is on
			metadata = if (mode == HomeMode.ANIME && kind == StreamingKind.TV_MOVIES && metadata != HomeMetadata.SOURCES) {
				HomeMetadata.SIMKL
			} else {
				metadata
			},
			sourceNames = settings.getHomeSources(mode),
			include = settings.homeGenresInclude,
			exclude = settings.homeGenresExclude,
			// NSFW mode is global now: off hides 18+ sources and adult titles everywhere, Home included
			hideNsfw = settings.isNsfwContentDisabled || settings.isHomeHideNsfw,
			banner = settings.homeBannerStyle,
			shelfStyle = settings.shelfStyle, continueStyle = settings.continueStyle,
			visualTheme = settings.homeVisualTheme,
			getsuBanner = settings.getsuBannerStyle,
			autoRotate = settings.isHomeBannerAutoRotate,
			hiddenCarousels = settings.homeHiddenCarousels,
			streamingKind = kind,
		)
	}

	private fun homeConfigFlow(): Flow<HomeConfig> {
		fun <T> pref(key: String, read: AppSettings.() -> T): Flow<Any?> =
			settings.observeAsFlow(key, read).map { it }
		return combine(
			listOf(
				pref(AppSettings.KEY_HOME_MODE) { homeMode },
				pref(AppSettings.KEY_STREAMING_KIND) { streamingKind },
				pref(AppSettings.KEY_HOME_METADATA) { homeMetadata },
				pref(AppSettings.KEY_HOME_PROVIDER) { homeMetadataProvider },
				pref(AppSettings.KEY_HOME_CATALOGUE) { isHomeSourceCatalogue },
				pref(AppSettings.KEY_HOME_SOURCES_MANGA) { getHomeSources(HomeMode.MANGA) },
				pref(AppSettings.KEY_HOME_SOURCES_NOVEL) { getHomeSources(HomeMode.NOVEL) },
				pref(AppSettings.KEY_HOME_SOURCES_ANIME) { getHomeSources(HomeMode.ANIME) },
				pref(AppSettings.KEY_HOME_GENRES_INCLUDE) { homeGenresInclude },
				pref(AppSettings.KEY_HOME_GENRES_EXCLUDE) { homeGenresExclude },
				pref(AppSettings.KEY_HOME_HIDE_NSFW) { isHomeHideNsfw },
				pref(AppSettings.KEY_CONTENT_FILTER) { contentFilter },
				pref(AppSettings.KEY_HOME_BANNER_STYLE) { homeBannerStyle },
				pref(AppSettings.KEY_SHELF) { shelfStyle },
                pref(AppSettings.KEY_CONTINUE_STYLE) { continueStyle },
				pref(AppSettings.KEY_HOME_VISUAL_THEME) { homeVisualTheme },
				pref(AppSettings.KEY_ACTIVE_INTERFACE) { activeStyle },
				pref(AppSettings.KEY_INSTALLED_INTERFACES) { activeStyle },
				pref(AppSettings.KEY_GETSU_BANNER_STYLE) { getsuBannerStyle },
				pref(AppSettings.KEY_HOME_BANNER_ROTATE) { isHomeBannerAutoRotate },
				pref(AppSettings.KEY_HOME_HIDDEN_CAROUSELS) { homeHiddenCarousels },
			),
		) { readConfig() }.distinctUntilChanged()
	}

	/** Pull-to-refresh: re-run the local tracker and suggestions, then reload every remote block. */
	fun refresh() {
		launchLoadingJob(Dispatchers.Default) {
			refreshTick.value += 1
			if (settings.isTrackerEnabled) {
				trackScheduler.startNow()
			}
			if (settings.isSuggestionsEnabled) {
				suggestionsScheduler.startNow()
			}
		}
	}

	fun openRandom() {
		launchJob(Dispatchers.Default) {
			onOpenManga.call(exploreRepository.findRandomManga(tagsLimit = 8, mode = config.value.mode))
		}
	}

	// ---- New chapters from the local tracker -------------------------------------------------

	private fun updatesRow(): Flow<HomeRow> =
		settings.observeAsFlow(AppSettings.KEY_TRACKER_ENABLED) { isTrackerEnabled }
			.flatMapLatest { enabled ->
				if (!enabled) {
					flowOf(emptyRow("updates", HomeRowKind.UPDATES, R.string.home_new_chapters_row))
				} else {
					val options = if (settings.isNsfwContentDisabled) setOf(ListFilterOption.SFW) else emptySet()
					combine(
						trackingRepository.observeTrackingLog(FEED_LIMIT, options),
						// Re-map when reading progress changes so the counts stay truthful.
						db.invalidationTracker.createFlow(tables = arrayOf(TABLE_HISTORY), emitInitialState = true),
						modeFlow(),
						config,
					) { log, _, mode, cfg ->
						val items = log.map { mangaListMapper.toFeedItem(it) }
							.filter { it.isNew && it.manga.isShownIn(cfg) && it.manga.passesFilters(cfg) }
							.distinctBy { it.manga.id }
						HomeRow(
							id = "updates",
							kind = HomeRowKind.UPDATES,
							titleRes = if (mode == HomeMode.ANIME) R.string.home_new_episodes_row else R.string.home_new_chapters_row,
							state = if (items.isEmpty()) {
								HomeSectionState.Hidden
							} else {
								HomeSectionState.Content(items.map { it.toPoster() })
							},
						)
					}.catch { emit(emptyRow("updates", HomeRowKind.UPDATES, R.string.home_new_chapters_row)) }
				}
			}

	// ---- Continue on AniList / MAL / MangaBaka ----------------------------------------------

	private fun trackerRows(): Flow<List<HomeRow>> {
		val ordered = scrobblers.sortedBy { TRACKER_ORDER.indexOf(it.scrobblerService).let { i -> if (i < 0) 99 else i } }
		if (ordered.isEmpty()) return flowOf(emptyList())
		// The merged "Sync library" row leads; the per-tracker rows only show while it is not available
		val rows = combine(listOf(syncRow()) + ordered.map(::trackerRow)) { rows -> rows.toList() }
		return combine(rows, config) { raw, cfg ->
			raw.map { row ->
				val content = row.state as? HomeSectionState.Content ?: return@map row
				val visible = content.items.filter { poster ->
					val entry = poster.trackerEntry ?: return@filter false
					if (entry.isAnime && entry.isTvShow != cfg.isTvMovies) return@filter false
					val local = poster.localMangaId?.let { metadataOpener.findStored(it) }?.takeIf { it.isShownIn(cfg) }
					org.koitharu.kotatsu.metadata.matchesHomeTerms(
						entry.terms + local?.tags.orEmpty().map { it.title }, cfg.include, cfg.exclude,
						cfg.hideNsfw, entry.adult || local?.unsafeOnHome() == true,
					)
				}
				row.copy(state = if (visible.isEmpty()) HomeSectionState.Hidden else HomeSectionState.Content(visible))
			}
		}
	}

	/**
	 * What the user is reading across every signed-in tracker, one poster per title however many trackers
	 * have it. Only shown with two or more trackers; "See all" opens the whole Sync Library.
	 */
	/** False once "Sync library" is switched off: the per-tracker rows then show even with two or more trackers. */
	private fun syncShownFlow(): Flow<Boolean> =
		settings.observeAsFlow(AppSettings.KEY_HOME_HIDDEN_CAROUSELS) { HomeCarousel.SYNC.key !in homeHiddenCarousels }
			.distinctUntilChanged()

	private fun syncRow(): Flow<HomeRow> =
		combine(refreshTick, modeFlow(), syncShownFlow(), tvMoviesFlow()) { _, mode, shown, tv -> Triple(mode, shown, tv) }.flatMapLatest { (mode, shown, tv) ->
			flow {
				// The trackers only know anime, manga and novels: TV & Movies has no sync row
				if (!shown || tv || !trackerSynchronizer.canSync) {
					emit(syncRowOf(HomeSectionState.Hidden))
					return@flow
				}
				emit(syncRowOf(HomeSectionState.Loading))
				val merged = runCatchingCancellable {
					trackerSynchronizer.loadReading(mode == HomeMode.ANIME, mode == HomeMode.NOVEL, TRACKER_LIST_SIZE)
				}.getOrNull()
				if (merged == null || merged.entries.isEmpty()) {
					emit(syncRowOf(HomeSectionState.Hidden))
				} else {
					emit(
						syncRowOf(
							HomeSectionState.Content(
								merged.entries.map { it.asReadingEntry().toPoster(merged.localMangaId(it)) },
							),
						),
					)
				}
			}
		}

	private fun syncRowOf(state: HomeSectionState<HomePoster>) = HomeRow(
		id = "tracker_sync",
		kind = HomeRowKind.SYNC,
		titleRes = R.string.ds_sync_library,
		state = state,
	)

	private fun trackerRow(scrobbler: Scrobbler): Flow<HomeRow> {
		val service = scrobbler.scrobblerService
		val id = "tracker_${service.id}"
		return combine(refreshTick, modeFlow(), syncShownFlow(), tvMoviesFlow()) { _, mode, shown, tv -> Triple(mode, shown, tv) }.flatMapLatest { (mode, syncShown, tv) ->
			flow {
				// With two or more trackers the Sync library row already holds every title, so a row per
				// tracker would only repeat it; Sync library has a tracker filter for telling them apart.
				// If the user switched Sync library off, the per-tracker rows take its place.
				// AniList, MAL and the rest only know anime, manga and novels; Simkl is the one tracker of TV & Movies
				val isSimkl = service == ScrobblerService.SIMKL
				if (!scrobbler.isEnabled || (tv && !isSimkl) || (!tv && trackerSynchronizer.canSync && syncShown)) {
					emit(trackerRowOf(id, service, HomeSectionState.Hidden))
					return@flow
				}
				emit(trackerRowOf(id, service, HomeSectionState.Loading))
				// Each mode lists its own kind from the tracker: anime, manga or light novels
				val anime = mode == HomeMode.ANIME
				val entries = (if (tv && isSimkl) {
					scrobbler.getTvLibrary().filter { it.status == "READING" }.sortedByDescending { it.updatedAt }
				} else scrobbler.getReadingList(TRACKER_LIST_SIZE * 2, anime))
					.filter { if (anime) it.isAnime && it.isTvShow == tv else !it.isAnime && it.isNovel == (mode == HomeMode.NOVEL) }
					.take(TRACKER_LIST_SIZE)
				if (entries.isEmpty()) {
					emit(trackerRowOf(id, service, HomeSectionState.Hidden))
				} else {
					// Entries already linked to a local manga open its details page directly.
					emitAll(
						db.getScrobblingDao().observe(service.id).map { links ->
							val byTarget = links.associate { it.targetId to it.mangaId }
							trackerRowOf(
								id,
								service,
								HomeSectionState.Content(entries.map { it.toPoster(byTarget[it.targetId]) }),
							)
						},
					)
				}
			}
		}
	}

	private fun trackerRowOf(id: String, service: ScrobblerService, state: HomeSectionState<HomePoster>) = HomeRow(
		id = id,
		kind = HomeRowKind.TRACKER,
		titleRes = R.string.home_continue_on,
		titleArgRes = service.titleResId,
		state = state,
	)

	// Local sessions have exact playback positions. Fill remaining places with synced progress.
    private fun continueShelf(local: HomeRow, trackers: List<HomeRow>, cfg: HomeConfig): HomeRow {
        val watching = cfg.mode == HomeMode.ANIME
        val sessions = (local.state as? HomeSectionState.Content)?.items.orEmpty()
            .filter { it.resume?.watching == watching && it.manga?.isShownIn(cfg) == true }
        val ids = sessions.mapNotNull { it.manga?.id }.toSet()
        val tracked = trackers.flatMap { (it.state as? HomeSectionState.Content)?.items.orEmpty() }
            .sortedByDescending { it.trackerEntry?.updatedAt }
            .mapNotNull { poster ->
                val entry = poster.trackerEntry ?: return@mapNotNull null
                if (entry.isAnime != watching || poster.localMangaId in ids ||
                    (watching && entry.isTvShow != cfg.isTvMovies) ||
                    (!watching && entry.isNovel != cfg.isNovel) ||
                    entry.chapter <= 0 || entry.status in setOf("COMPLETED","DROPPED","PLANNING") ||
                    (entry.totalChapters > 0 && entry.chapter >= entry.totalChapters)) return@mapNotNull null
                val label = if (watching) "Episode ${entry.chapter + 1}" else "Chapter ${entry.chapter}"
                poster.copy(resume = org.koitharu.kotatsu.home.ui.model.ResumeInfo(
                    watching, label, null, entry.totalChapters, null, 0L, 0f))
            }
        val items = (sessions + tracked).distinctBy { it.title.trim().lowercase() }.take(LOCAL_CONTINUE_SIZE)
        return local.copy(titleRes = if (watching) R.string.home_continue_watching else R.string.home_continue_reading,
            state = if (items.isEmpty()) HomeSectionState.Hidden else HomeSectionState.Content(items))
    }

    /** The Home genre filters and NSFW mode, applied to rows that come from the user's own titles. */
	private fun Manga.unsafeOnHome(): Boolean = isNsfw() ||
		org.koitharu.kotatsu.core.model.MangaSource(source.name).isNsfw()

	private fun Manga.passesFilters(cfg: HomeConfig): Boolean {
		val names = tags.map { it.title }
		return org.koitharu.kotatsu.metadata.matchesHomeTerms(names, cfg.include, cfg.exclude, cfg.hideNsfw, unsafeOnHome())
	}

	private val previewSlots = kotlinx.coroutines.sync.Semaphore(4)

    private val recoveredEpisodes = android.util.LruCache<Pair<Long, Long>, org.koitharu.kotatsu.home.ui.model.ResumeInfo>(32)

    // Older history rows may contain only a source chapter ID. Never assume that ID is an episode number.
    private suspend fun recoverEpisode(item: HomePoster): HomePoster {
        val info = item.resume ?: return item
        val manga = item.manga ?: return item
        val id = info.episodeId?.takeUnless { it == -1L } ?: return item
        if (info.episodeNumber != null || item.trackerEntry != null) return item
        val key = manga.id to id
        recoveredEpisodes.get(key)?.let { return item.copy(resume = it.copy(progress = info.progress, duration = info.duration)) }
        val chapters = runCatchingCancellable {
            kotlinx.coroutines.withTimeoutOrNull(8000) {
                mangaRepositoryFactory.create(manga.source).getDetails(manga).chapters
            }
        }.getOrNull() ?: return item
        val episode = chapters.firstOrNull { it.id == id } ?: return item
        val still = org.koitharu.kotatsu.anime.AnimeEpisodeMeta.previews[id]
            ?.takeIf { it.isNotBlank() && it != manga.coverUrl && it != manga.largeCoverUrl }
        val resolved = info.copy(
            episodeNumber = episode.number.toInt().takeIf { it > 0 && it.toFloat() == episode.number },
            label = org.koitharu.kotatsu.anime.player.AnimePlaybackSession.episodeLabel(episode),
            episode = episode.title, count = chapters.size, still = still,
        )
        recoveredEpisodes.put(key, resolved)
        return item.copy(resume = resolved)
    }

    suspend fun resolveEpisode(item: HomePoster): HomePoster = kotlinx.coroutines.withContext(Dispatchers.IO) {
        if (item.resume?.watching != true || item.resume.still != null) return@withContext item
        val tracker = item.trackerEntry
        previewSlots.acquire()
        try {
            val current = recoverEpisode(item)
            val info = current.resume ?: return@withContext current
            if (info.still != null) return@withContext current
            val preview = runCatchingCancellable {
                kotlinx.coroutines.withTimeoutOrNull(10000) {
                    if (tracker != null) {
                        if (!tracker.isAnime || tracker.isTvShow || tracker.chapter < 0) return@withTimeoutOrNull null
                        when (tracker.service) {
                            ScrobblerService.ANILIST, ScrobblerService.MAL ->
                                aniListRepository.episodePreview(tracker.targetId, tracker.service == ScrobblerService.MAL, tracker.chapter + 1)
                            else -> item.localMangaId?.let { metadataOpener.findStored(it) }?.let {
                                aniListRepository.mappedPreview(db, it, tracker.chapter + 1)
                            }
                        }
                    } else {
                        val manga = item.manga ?: return@withTimeoutOrNull null
                        val number = info.episodeNumber ?: return@withTimeoutOrNull null
                        if (manga.source.isTvMoviesSource) return@withTimeoutOrNull null
                        aniListRepository.mappedPreview(db, manga, number)
                    }
                }
            }.getOrNull() ?: return@withContext current
            current.copy(resume = info.copy(
                still = preview.image,
                episode = preview.title ?: info.episode,
                duration = info.duration.takeIf { it > 0 } ?: preview.duration,
            ))
        } finally {
            previewSlots.release()
        }
    }

    private fun localContinueRow(): Flow<HomeRow> = combine(
		// Read further back so a run of one mode does not empty the other modes' shelf
		historyRepository.observeAll(LOCAL_CONTINUE_SIZE * 10),
		modeFlow(),
		config,
	) { all, mode, cfg -> all.filter { it.isShownIn(cfg) && it.passesFilters(cfg) }.take(LOCAL_CONTINUE_SIZE) }
		.map { list ->
			HomeRow(
				id = "local",
				kind = HomeRowKind.LOCAL,
				titleRes = if (config.value.mode == HomeMode.ANIME) R.string.home_continue_watching else R.string.home_continue_reading,
				state = if (list.isEmpty()) {
					HomeSectionState.Hidden
				} else {
					HomeSectionState.Content(list.map { manga ->
                        val history = historyRepository.getOne(manga)
                        val watching = config.value.mode == HomeMode.ANIME
                        val id = history?.chapterId ?: -1L
                        val chapter = db.getChaptersDao().find(manga.id, id)
                        val saved = if (watching) settings.episodeArt(manga.id, id) else null
                        val number = (chapter?.number ?: saved?.optDouble("number")?.toFloat())
                            ?.takeIf { it.isFinite() && it > 0 }?.toString()?.removeSuffix(".0")
                        val name = chapter?.title?.takeIf { it.isNotBlank() } ?: saved?.optString("name")
                        val label = if (number == null) name.orEmpty().ifBlank { "Continue" }
                            else (if (watching) "Episode " else "Chapter ") + number
                        val custom = db.getPreferencesDao().find(manga.id)?.coverUrlOverride?.takeIf { it.isNotBlank() }
                        val cover = custom ?: manga.coverUrl?.takeIf { it.isNotBlank() } ?: manga.largeCoverUrl
                        manga.toPoster().copy(coverUrl = cover, resume = org.koitharu.kotatsu.home.ui.model.ResumeInfo(
                            watching, label, name, history?.chaptersCount ?: 0,
                            sequenceOf(saved?.optString("url"), org.koitharu.kotatsu.anime.AnimeEpisodeMeta.previews[id])
                                .filterNotNull().firstOrNull { it.isNotBlank() && it != "null" && it != manga.coverUrl && it != manga.largeCoverUrl },
                            saved?.optLong("ms") ?: 0L, history?.percent ?: 0f, id, number?.toIntOrNull()))
                    })
				},
			)
		}
		.catch { emit(emptyRow("local", HomeRowKind.LOCAL, R.string.home_continue_reading)) }

	// ---- Source lists ------------------------------------------------------------------------

	private fun reloadTrigger(): Flow<Unit> = combine(
		// Re-query when the set of enabled sources changes (e.g. extensions finish loading)...
		sourcesRepository.observeEnabledSources().map { sources -> sources.map { it.name } }.distinctUntilChanged(),
		// ...when the user pulls to refresh...
		refreshTick,
		// ...toggles the NSFW filter...
		settings.observeAsFlow(AppSettings.KEY_CONTENT_FILTER) { isNsfwContentDisabled },
		// ...or changes mode, sources, metadata or genre filters on Home.
		config,
	) { _, _, _, _ -> }

	/**
	 * One carousel per favourites category the user picked in Settings > Appearance, newest first.
	 * Updates live as the category changes.
	 */
	private fun favouriteRows(): Flow<List<HomeRow>> = combine(
		settings.observeAsFlow(AppSettings.KEY_HOME_FAV_CATEGORIES) { homeFavCategories },
		config,
	) { ids, cfg -> ids to cfg }.flatMapLatest { (ids, cfg) ->
		if (ids.isEmpty()) {
			flowOf(emptyList())
		} else {
			favouritesRepository.observeCategories().flatMapLatest { categories ->
				val chosen = categories.filter { it.id in ids && it.mediaTag.matchesMode(cfg.mode, cfg.streamingKind) }
				if (chosen.isEmpty()) {
					flowOf(emptyList())
				} else {
					combine(
						chosen.map { category ->
							favouritesRepository.observeAll(category.id, ListSortOrder.NEWEST, emptySet(), Int.MAX_VALUE)
								.map { list ->
									val items = list.filter { it.isShownIn(cfg) && it.passesFilters(cfg) }
										
									HomeRow(
										id = "fav_${category.id}",
										kind = HomeRowKind.FAVOURITES,
										titleRes = 0,
										title = category.title,
										state = if (items.isEmpty()) {
											HomeSectionState.Hidden
										} else {
											HomeSectionState.Content(items.map { it.toPoster() })
										},
									)
								}
						},
					) { rows -> rows.toList() }
				}
			}
		}
	}.catch { emit(emptyList()) }

	private fun modeFlow(): Flow<HomeMode> = config.map { it.mode }.distinctUntilChanged()

	/** True while Home shows TV & Movies, which has no trackers, no anime categories and no anime metadata. */
	private fun tvMoviesFlow(): Flow<Boolean> = config.map { it.isTvMovies }.distinctUntilChanged()

	/** The user's own title belongs on this Home: right mode, and in Streaming the right half (anime or TV & Movies). */
	private fun Manga.isShownIn(cfg: HomeConfig): Boolean =
		source.contentMode == cfg.mode && (cfg.mode != HomeMode.ANIME || source.isInStreamingKind(cfg.streamingKind))

	// These filtered rows load concurrently with Trending. Reuse their artwork instead of
	// blocking on a second network call or labelling their titles as trending.
	private fun fallbackBanner(vararg rows: HomeRow): HomeSectionState.Content<HeroItem>? {
		for (row in rows) {
			val posters = (row.state as? HomeSectionState.Content)?.items ?: continue
			val items = posters.asSequence().filter { !it.coverUrl.isNullOrBlank() }.take(HERO_SIZE).map {
				HeroItem(
					key = it.key, title = it.title, coverUrl = it.coverUrl, bannerUrl = null,
					genres = it.manga?.tags?.map { tag -> tag.title }.orEmpty(),
					badge = row.kind.name, manga = it.manga, names = it.altTitles, rating = it.rating, meta = it.meta,
				)
			}.toList()
			if (items.isNotEmpty()) return HomeSectionState.Content(items)
		}
		return null
	}

	private data class BannerRequest(
		val query: org.koitharu.kotatsu.explore.domain.HomeQuery,
		val metadata: HomeMetadata,
		val sources: Set<String>,
		val filter: org.koitharu.kotatsu.core.model.ContentWarning,
	) {
		val slot get() = "home_cached_banner_${query.mode}_${query.streamingKind}"
		// Tracker results do not depend on which extensions have finished initializing.
		val signature get() = "$metadata|$filter|$query"
	}

	private fun readBanner(key: BannerRequest): List<HeroItem>? {
		val json = settings.cachedBanner(key.slot, key.signature) ?: return null
		val items = org.koitharu.kotatsu.home.ui.model.HeroSnapshot.decode(json).mapNotNull { snap ->
			val id = snap.metaId ?: return@mapNotNull null
			HeroItem(
				key = "a${key.metadata.name}$id", title = snap.title, coverUrl = snap.coverUrl,
				bannerUrl = snap.bannerUrl, genres = snap.genres, badge = snap.badge, rating = snap.rating,
				description = snap.description, names = listOf(snap.title),
				meta = org.koitharu.kotatsu.metadata.MetaRef(key.metadata, id, key.query.mode),
			)
		}
		return items.takeIf { it.isNotEmpty() }?.also { banners.put(key, it) }
	}

	// Keep refreshes local to the same discovery settings. Never reuse another mode's artwork.
	private val banners = android.util.LruCache<BannerRequest, List<HeroItem>>(4)

	private fun trendingFlow(): Flow<HomeSectionState<HeroItem>> = combine(
		config, sourcesRepository.observeEnabledSources(), refreshTick,
		settings.observeAsFlow(AppSettings.KEY_CONTENT_FILTER) { contentFilter },
	) { cfg, sources, tick, filter ->
		val names = sources.filter { it.isInMode(cfg.mode, cfg.streamingKind) }.mapTo(mutableSetOf()) { it.name }
		Triple(BannerRequest(cfg.query, cfg.metadata, names, filter), tick, cfg)
	}.distinctUntilChanged { old, new -> old.first == new.first && old.second == new.second }
		.flatMapLatest { (key, _, cfg) ->
			flow<HomeSectionState<HeroItem>> {
				val previous = banners.get(key) ?: readBanner(key)
				emit(previous?.let { HomeSectionState.Content(it) } ?: HomeSectionState.Loading)
				var raw = emptyList<Manga>()
				var items = emptyList<HeroItem>()
				for (attempt in 0..1) {
					if (attempt > 0) kotlinx.coroutines.delay(1500)
					if (isMetaActive(cfg)) items = loadMetaTrending(cfg).filter { !it.coverUrl.isNullOrBlank() }
					if (items.isNotEmpty()) break
					raw = try {
						exploreRepository.getTrending(TRENDING_SIZE, query = cfg.query).filter { !it.coverUrl.isNullOrBlank() && (!cfg.hideNsfw || !it.unsafeOnHome()) }
					} catch (e: kotlinx.coroutines.CancellationException) {
						throw e
					} catch (_: Exception) {
						emptyList()
					}
					items = raw.map { it.toHero() }
					if (items.isNotEmpty()) break

				}
				if (items.isEmpty()) {
					if (previous == null) emit(HomeSectionState.Hidden)
					return@flow
				}
				banners.put(key, items)
				if (items.first().meta != null) {
					settings.saveBanner(key.slot, key.signature, org.koitharu.kotatsu.home.ui.model.HeroSnapshot.encode(items))
				}
				emit(HomeSectionState.Content(items))
				if (raw.isNotEmpty()) {
					val detailed = withDetails(raw, DETAILED_HEROES)
					val enriched = detailed + items.drop(DETAILED_HEROES)
					banners.put(key, enriched)
					if (enriched != items) emit(HomeSectionState.Content(enriched))
				}
			}.catch {
				// A failed detail request must not remove an already rendered banner.
				if (banners.get(key) == null) emit(HomeSectionState.Hidden)
			}
		}

	/** The metadata provider's trending list with the Home filters applied. Empty on any failure so Home falls back to the sources. */
	private suspend fun loadMetaTrending(cfg: HomeConfig): List<HeroItem> {
		val label = when (cfg.metadata) {
			HomeMetadata.ANILIST -> "ANILIST"
			HomeMetadata.MAL -> "MYANIMELIST"
			HomeMetadata.MANGABAKA -> "MANGABAKA"
			HomeMetadata.SIMKL -> "SIMKL"
			HomeMetadata.SOURCES -> ""
		}
		return loadMetaTitles(cfg, org.koitharu.kotatsu.metadata.MetaList.TRENDING, TRENDING_SIZE).mapIndexed { index, t ->
			HeroItem(
				key = "a${cfg.metadata.name}${t.id}",
				title = t.title,
				coverUrl = t.coverUrl,
				bannerUrl = t.bannerUrl,
				genres = t.genres,
				badge = "#${index + 1} TRENDING ON $label",
				names = t.names,
				rating = t.score,
				description = t.description?.cleanSynopsis(),
				meta = org.koitharu.kotatsu.metadata.MetaRef(cfg.metadata, t.id, cfg.mode),
			)
		}
	}

	private fun listRow(
		id: String,
		kind: HomeRowKind,
		titleRes: Int,
		metaKind: org.koitharu.kotatsu.metadata.MetaList,
		load: suspend () -> List<Manga>,
	): Flow<HomeRow> = reloadTrigger().flatMapLatest {
		flow {
			emit(HomeRow(id, kind, titleRes, state = HomeSectionState.Loading))
			// With a tracker as the metadata source the row comes from the tracker; if it has nothing for this
			// row (MAL has no recent manga, a request failed) the sources fill in so the row is never missing.
			val cfg = config.value
			val fromMeta = if (isMetaActive(cfg)) loadMetaPosters(cfg, metaKind) else emptyList()
			val posters = fromMeta.ifEmpty { load().map { it.toPoster() } }
			emit(
				HomeRow(
					id, kind,
					// Anime has its own wording: what just aired is "New episodes"
					if (kind == HomeRowKind.RECENT && cfg.mode == HomeMode.ANIME) {
						if (cfg.isTvMovies) R.string.home_new_releases_row else R.string.home_new_episodes_row
					} else {
						titleRes
					},
					state = if (posters.isEmpty()) HomeSectionState.Hidden else HomeSectionState.Content(posters),
				),
			)
		}.catch { emit(emptyRow(id, kind, titleRes)) }
	}.onStart { emit(HomeRow(id, kind, titleRes, state = HomeSectionState.Loading)) }

	// AniList and MAL only know anime, so the TV & Movies half of Streaming reads from Simkl (see readConfig) or,
	// with the source catalogue on, from its own sources.
	private fun isMetaActive(cfg: HomeConfig) = metadataRepository.supports(cfg.metadata, cfg.mode, cfg.isTvMovies)

	private suspend fun loadMetaTitles(cfg: HomeConfig, kind: org.koitharu.kotatsu.metadata.MetaList, limit: Int) = runCatching {
		metadataRepository.list(
			provider = cfg.metadata,
			kind = kind,
			mode = cfg.mode,
			tv = cfg.isTvMovies,
			limit = limit,
			include = cfg.include,
			exclude = cfg.exclude,
			hideAdult = settings.isNsfwContentDisabled || cfg.hideNsfw,
		)
	}.getOrDefault(emptyList())

	private suspend fun loadMetaPosters(cfg: HomeConfig, kind: org.koitharu.kotatsu.metadata.MetaList): List<HomePoster> =
		loadMetaTitles(cfg, kind, ROW_SIZE).map { t ->
			HomePoster(
				key = "${cfg.metadata.name}${kind.name}${t.id}",
				title = t.title,
				coverUrl = t.coverUrl,
				rating = t.score,
				altTitles = t.names.ifEmpty { listOf(t.title) },
				meta = org.koitharu.kotatsu.metadata.MetaRef(cfg.metadata, t.id, cfg.mode),
			)
		}

	// ---- Mapping -----------------------------------------------------------------------------

	private fun emptyRow(id: String, kind: HomeRowKind, titleRes: Int) =
		HomeRow(id, kind, titleRes, state = HomeSectionState.Hidden)

	private fun Manga.toPoster() = HomePoster(
		key = "m$id",
		title = title,
		coverUrl = coverUrl,
		manga = this,
		rating = rating.takeIf { it >= 0f }?.times(10f),
	)

	/** Plain, single-line synopsis: markup and line breaks removed. */
	private fun String.cleanSynopsis(): String? =
		androidx.core.text.HtmlCompat.fromHtml(this, androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT)
			.toString().replace(Regex("\\s+"), " ").trim().takeIf { it.isNotEmpty() }

	/** The first [count] of [list] as hero items with synopsis, genres and rating taken from their detail pages. */
	private suspend fun withDetails(list: List<Manga>, count: Int): List<HeroItem> = kotlinx.coroutines.coroutineScope {
		list.take(count).map { manga ->
			async(Dispatchers.IO) {
				val base = manga.toHero()
				if (base.description != null && base.genres.isNotEmpty()) return@async base
				val details = kotlinx.coroutines.withTimeoutOrNull(DETAILS_TIMEOUT_MS) {
					runCatching { mangaRepositoryFactory.create(manga.source).getDetails(manga) }.getOrNull()
				} ?: return@async base
				base.copy(
					description = base.description ?: details.description?.cleanSynopsis(),
					genres = base.genres.ifEmpty { details.tags.map { it.title }.take(3) },
					rating = base.rating ?: details.rating.takeIf { it >= 0f }?.times(10f),
				)
			}
		}.map { it.await() }
	}

	private fun Manga.toHero() = HeroItem(
		key = "m$id",
		title = title,
		coverUrl = coverUrl,
		bannerUrl = null,
		genres = tags.map { it.title }.take(3),
		manga = this,
		names = listOf(title) + altTitles,
		rating = rating.takeIf { it >= 0f }?.times(10f),
		description = description?.cleanSynopsis(),
	)

	private fun HeroItem.toPoster() = HomePoster(
		key = key,
		title = title,
		coverUrl = coverUrl,
		manga = manga,
		rating = rating,
		altTitles = if (manga == null) names else emptyList(),
		meta = meta,
	)

	private fun FeedItem.toPoster() = HomePoster(
		key = "f$id",
		title = title,
		coverUrl = imageUrl,
		manga = manga,
		newCount = chapters.count { it.isNew },
	)

	private fun TrackerReadingEntry.toPoster(localMangaId: Long?) = HomePoster(
		key = "t${service.id}_$targetId",
		title = title,
		coverUrl = coverUrl,
		trackerEntry = this,
		localMangaId = localMangaId,
		chapter = chapter,
		altTitles = (listOf(title) + altTitles).distinct(),
	)

	companion object {

		private const val HERO_SIZE = 6
		private const val DETAILED_HEROES = 6
		private const val DETAILS_TIMEOUT_MS = 6000L
		private const val TRENDING_SIZE = 18
		private const val ROW_SIZE = 15
		
		private const val FEED_LIMIT = 15
		private const val LOCAL_CONTINUE_SIZE = 15
		private const val TRACKER_LIST_SIZE = 20

		private val TRACKER_ORDER = listOf(
			ScrobblerService.ANILIST,
			ScrobblerService.MAL,
			ScrobblerService.MANGABAKA,
			ScrobblerService.KITSU,
			ScrobblerService.SHIKIMORI,
			ScrobblerService.SIMKL,
		)
	}
}
