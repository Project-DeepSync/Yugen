package org.koitharu.kotatsu.suggestions.domain

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.koitharu.kotatsu.core.model.isNsfw
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaListFilter
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.parsers.model.SortOrder

/** Per-screen cursors. Offset counts raw results, including items rejected by filters. */
internal class SuggestionPager(
	private val factory: MangaRepository.Factory,
	sources: List<MangaSource>,
	private val filters: Set<ListFilterOption>,
	private val blocked: TagsBlacklist,
	private val safe: Boolean,
	preferred: Set<String>,
	recent: List<Manga>,
	saved: List<Manga>,
) {
	private val affinity = mutableMapOf<String, Float>()
	private val known = (recent + saved).mapTo(HashSet()) { it.title.trim().lowercase() }
	private val seenIds = (recent + saved).mapTo(HashSet()) { it.id }
	private val selected = preferred.mapTo(HashSet()) { it.lowercase() }
	private val allowedSources = sources.mapTo(HashSet()) { it.name }
	private val selectedSources = filters.filterIsInstance<ListFilterOption.Source>().map { it.mangaSource.name }
	private val state = filters.filterIsInstance<ListFilterOption.State>().firstOrNull()?.state
	private val selectedTags = filters.filterIsInstance<ListFilterOption.Tag>().map { it.tag.title.lowercase() }
	private val queue = ArrayDeque<Cursor>()

	init {
		fun learn(items: List<Manga>, weight: Float) {
			items.forEachIndexed { i, manga ->
				for (tag in manga.tags) {
					val key = tag.title.lowercase()
					affinity[key] = (affinity[key] ?: 0f) + weight / (1f + i / 15f)
				}
			}
		}
		learn(recent, 1f)
		learn(saved, 1.6f)
		for (source in sources.distinctBy { it.name }) {
			if (safe && source.isNsfw()) continue
			if (selectedSources.isNotEmpty() && source.name !in selectedSources) continue
			queue.addLast(Cursor(source))
		}
	}

	private fun score(item: Manga): Float = item.tags.sumOf {
		val tag = it.title.lowercase()
		((if (tag in selected) 12f else 0f) + (affinity[tag] ?: 0f).coerceAtMost(5f)).toDouble()
	}.toFloat() / kotlin.math.sqrt(item.tags.size.coerceAtLeast(1).toFloat())

	fun rank(items: List<Manga>): List<Manga> = items.asSequence()
		.filter { it.source.name in allowedSources && it !in blocked }
		.filter { state == null || it.state == state }
		.filter { !(safe || ListFilterOption.SFW in filters) || !it.isNsfw() }
		.filter { ListFilterOption.Macro.NSFW !in filters || it.isNsfw() }
		.filter { selectedTags.isEmpty() || it.tags.any { tag -> tag.title.lowercase() in selectedTags } }
		.filter { it.id !in seenIds && it.title.trim().lowercase() !in known }
		.map { it to score(it) }
		.sortedByDescending { it.second }
		.map { it.first }
		.filter { seenIds.add(it.id) && known.add(it.title.trim().lowercase()) }
		.toList()

	val hasMore get() = queue.isNotEmpty()

	suspend fun next(): List<Manga> = withContext(Dispatchers.IO) {
		val result = mutableListOf<Manga>()
		// Round-robin through providers. Never spin on an extension that repeats its last page.
		repeat(4) {
			val cursor = queue.removeFirstOrNull() ?: return@withContext result
			val raw = try {
				withTimeoutOrNull(8000L) { cursor.load() }.orEmpty()
			} catch (cancelled: CancellationException) {
				throw cancelled
			} catch (_: Exception) {
				emptyList()
			}
			if (raw.isNotEmpty() && cursor.pages.add(raw.map { it.id }.sorted())) {
				cursor.offset += raw.size
				queue.addLast(cursor)
				result += rank(raw)
				if (result.isNotEmpty()) return@withContext result
			}
		}
		result
	}

	private inner class Cursor(val source: MangaSource) {
		val pages = HashSet<List<Long>>()
		var offset = 0
		private val repo by lazy { factory.create(source) }
		private var filter: MangaListFilter? = null

		suspend fun load(): List<Manga> {
			if (filter == null) {
				val wanted = selectedTags.ifEmpty { selected.sorted() }
				val tags = if (wanted.isEmpty()) emptySet() else repo.getFilterOptions().availableTags
				val pick = wanted.firstNotNullOfOrNull { title ->
					tags.firstOrNull { it.title.equals(title, true) && it !in blocked }
				}
				filter = MangaListFilter(tags = setOfNotNull(pick))
			}
			val order = listOf(SortOrder.POPULARITY, SortOrder.RATING, SortOrder.UPDATED, SortOrder.NEWEST)
				.firstOrNull { it in repo.sortOrders } ?: repo.sortOrders.firstOrNull()
			return repo.getList(offset, order, filter)
		}
	}
}
