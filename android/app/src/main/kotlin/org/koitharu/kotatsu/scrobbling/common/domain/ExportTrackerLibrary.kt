package org.koitharu.kotatsu.scrobbling.common.domain

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.model.isInMode
import org.koitharu.kotatsu.core.model.isNsfw
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.explore.domain.ExploreRepository
import org.koitharu.kotatsu.favourites.domain.CategoryMediaTag
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.home.ui.model.HomeMode
import org.koitharu.kotatsu.home.ui.model.StreamingKind
import org.koitharu.kotatsu.list.domain.ListSortOrder
import org.koitharu.kotatsu.metadata.MetadataOpener
import org.koitharu.kotatsu.parsers.model.*
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.scrobbling.common.domain.model.TrackerReadingEntry

// An export is a local snapshot, never a push or a new remote list entry.
class ExportTrackerLibrary @Inject constructor(
    @ApplicationContext context: Context,
    private val db: MangaDatabase,
    private val favourites: FavouritesRepository,
    private val history: HistoryRepository,
    private val opener: MetadataOpener,
    private val explore: ExploreRepository,
    private val repositories: MangaRepository.Factory,
    private val settings: AppSettings,
) {
    private val saved = context.getSharedPreferences("tracker_export", Context.MODE_PRIVATE)
    private companion object { val lock = Mutex() }

    suspend fun run(groups: List<List<TrackerReadingEntry>>, progress: (Int, String) -> Unit): String =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val local = (favourites.getAllManga() + history.getList(0, 5000)).associateBy { it.id }.toMutableMap()
                val services = groups.flatten().map { it.service }.distinct()
                val links = services.associateWith { db.getScrobblingDao().observe(it.id).first() }
                val categories = favourites.observeCategories().first().toMutableList()
                var added = 0
                var reused = 0
                var advanced = 0
                val skipped = mutableListOf<String>()
                groups.forEachIndexed { i, entries ->
                    ensureActive()
                    val entry = entries.first()
                    withContext(Dispatchers.Main) { progress(i, entry.title) }
                    runCatchingCancellable {
                        check(entries.all { it.isAnime == entry.isAnime && it.isNovel == entry.isNovel && it.isTvShow == entry.isTvShow })
                        val mode = when {
                            entry.isAnime -> HomeMode.ANIME
                            entry.isNovel -> HomeMode.NOVEL
                            else -> HomeMode.MANGA
                        }
                        val kind = if (entry.isTvShow) StreamingKind.TV_MOVIES else StreamingKind.ANIME
                        val tag = if (entry.isTvShow) CategoryMediaTag.TV_MOVIES else CategoryMediaTag.valueOf(mode.name)
                        val names = entries.flatMap { listOf(it.title) + it.altTitles }.distinct()
                        val keys = names.map(TitleMatcher::normalize).filter { it.isNotBlank() }.toSet()
                        fun matches(m: Manga) = m.source.isInMode(mode, kind) &&
                            (listOf(m.title) + m.altTitles).any { TitleMatcher.normalize(it) in keys }
                        fun key(e: TrackerReadingEntry) = "$tag/${e.service.id}/${e.targetId}"
                        val linked = entries.flatMap { e ->
                            links[e.service].orEmpty().filter { it.targetId == e.targetId }.map { it.mangaId } +
                                listOfNotNull(saved.getLong(key(e), 0).takeIf { it != 0L })
                        }.distinct().mapNotNull { id -> local[id] ?: opener.findStored(id) }
                            .filter { it.source.isInMode(mode, kind) }
                        val candidates = linked.ifEmpty { local.values.filter(::matches) }
                        check(candidates.size <= 1) { "Multiple local matches" }
                        val manga = candidates.singleOrNull() ?: findSource(names, mode, kind, ::matches)
                            ?: error("No exact match")
                        val dao = db.getScrobblingDao()
                        val existing = dao.findAll(manga.id)
                        check(entries.none { e ->
                            existing.any { it.scrobbler == e.service.id && it.targetId != e.targetId } ||
                                saved.getLong("id/${manga.id}/${e.service.id}", e.targetId) != e.targetId
                        }) { "Conflicting tracker IDs" }
                        val chaptersRead = entries.maxOf { it.chapter }
                        val full = if (chaptersRead > 0) withTimeoutOrNull(12000) {
                            runCatchingCancellable { repositories.create(manga.source).getDetails(manga) }.getOrNull()
                        } else null
                        if (favourites.isFavorite(manga.id)) reused++ else {
                            val label = "Tracker • " + when (tag) {
                                CategoryMediaTag.TV_MOVIES -> "TV & Movies"
                                CategoryMediaTag.NOVEL -> "Novels"
                                else -> mode.name.lowercase().replaceFirstChar { it.uppercase() }
                            }
                            val category = categories.firstOrNull { it.title == label && it.mediaTag == tag }
                                ?: favourites.createCategory(label, ListSortOrder.ALPHABETIC, false, false, true,
                                    mediaTag = tag).also { categories.add(it) }
                            favourites.addToCategory(category.id, listOf(full ?: manga))
                            added++
                        }
                        local[manga.id] = manga
                        val edit = saved.edit()
                        for (e in entries) {
                            edit.putLong(key(e), manga.id).putLong("id/${manga.id}/${e.service.id}", e.targetId)
                        }
                        edit.putInt("progress/${manga.id}", maxOf(chaptersRead, saved.getInt("progress/${manga.id}", 0))).apply()
                        if (full != null) {
                            val branch = full.getBranches().maxByOrNull { it.value }?.key
                            val chapters = full.getChapters(branch)
                            val end = findRemoteProgressIndex(chapters, chaptersRead)
                            if (end >= 0 && history.advanceFromTracking(full, chapters, end, completedEpisode = entry.isAnime)) advanced++
                        }
                    }.onFailure { skipped += entry.title }
                }
                buildString {
                    append("Added $added · Reused $reused · Advanced $advanced")
                    if (skipped.isNotEmpty()) {
                        append("\n\nNeeds review (${skipped.size})\n")
                        append(skipped.joinToString("\n"))
                    }
                }
            }
        }

    private suspend fun findSource(names: List<String>, mode: HomeMode, kind: StreamingKind, matches: (Manga) -> Boolean): Manga? {
        for (source in explore.getEnabledSources(mode, kind)) {
            val repo = repositories.create(source)
            for (query in names.filter { it.isNotBlank() }.distinctBy(TitleMatcher::normalize)) {
                val results = withTimeoutOrNull(8000) {
                    runCatchingCancellable {
                        val order = if (SortOrder.RELEVANCE in repo.sortOrders) SortOrder.RELEVANCE else repo.defaultSortOrder
                        repo.getList(0, order, MangaListFilter(query = query))
                    }.getOrNull()
                }.orEmpty().filter { matches(it) && (!settings.isNsfwContentDisabled || !it.isNsfw()) }.distinctBy { it.id }
                if (results.size > 1) return null
                results.singleOrNull()?.let { return it }
            }
        }
        return null
    }
}
