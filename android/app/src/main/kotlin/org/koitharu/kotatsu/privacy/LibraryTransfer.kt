package org.koitharu.kotatsu.privacy

import androidx.room.withTransaction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koitharu.kotatsu.core.db.MangaDatabase

internal data class SpaceEntry(val id: Long, val name: String, val category: Boolean)

internal suspend fun MangaDatabase.transferChoices(): List<SpaceEntry> = buildList {
	getFavouriteCategoriesDao().findAll().forEach { add(SpaceEntry(it.categoryId.toLong(), it.title, true)) }
	val titles = getFavouritesDao().findAll().map { it.manga } + getHistoryDao().findAll(0, Int.MAX_VALUE).map { it.manga }
	titles.distinctBy { it.id }.sortedBy { it.title.lowercase() }.forEach {
		add(SpaceEntry(it.id, it.title, false))
	}
}

private val moveLock = Mutex()

/** Commit the copy first. A failed second transaction leaves duplicates, never a lost library. */
internal suspend fun moveLibraryEntry(from: MangaDatabase, to: MangaDatabase, entry: SpaceEntry) = moveLock.withLock {
	require(from !== to)
	val categories = from.getFavouriteCategoriesDao().findAll()
	val moving = mutableSetOf<Int>()
	if (entry.category) {
		moving.add(entry.id.toInt())
		check(categories.any { it.categoryId == entry.id.toInt() })
		while (moving.addAll(categories.filter { it.parentId in moving }.map { it.categoryId })) Unit
	}
	val memberships = from.getFavouritesDao().findAllForSync().filter { it.deletedAt == 0L }
	val ids = if (entry.category) memberships.filter { it.categoryId.toInt() in moving }.map { it.mangaId }.toSet()
		else setOf(entry.id)
	val links = memberships.filter { it.mangaId in ids }
	val needed = moving + links.map { it.categoryId.toInt() }
	val history = ids.associateWith { from.getHistoryDao().find(it) }
	val stats = ids.associateWith { from.getStatsDao().findAll(it) }
	val bookmarks = ids.associateWith { from.getBookmarksDao().findAll(it) }
	val titles = ids.associateWith { checkNotNull(from.getMangaDao().find(it)) }
	val chapters = ids.associateWith { from.getChaptersDao().findAll(it) }
	to.withTransaction {
		val dao = to.getFavouriteCategoriesDao()
		val existing = dao.findAll()
		val mapped = mutableMapOf<Int, Long>()
		val pending = categories.filter { it.categoryId in needed }.toMutableList()
		while (pending.isNotEmpty()) {
			val category = pending.firstOrNull { it.parentId !in needed || it.parentId in mapped } ?: pending.first()
			pending.remove(category)
			val parent = mapped[category.parentId]?.toInt()
			val match = existing.firstOrNull { it.title == category.title && it.mediaTag == category.mediaTag && it.parentId == parent }
			mapped[category.categoryId] = match?.categoryId?.toLong() ?: dao.insert(category.copy(
				categoryId = 0, parentId = parent, sortKey = dao.getNextSortKey(), track = false, downloadNewChapters = false,
			))
		}
		for (id in ids) {
			val row = titles.getValue(id)
			val prior = to.getHistoryDao().find(id)
			val saved = history[id]
			check(prior == null || saved == null || prior == saved) { "This title has progress in both spaces." }
			to.getTagsDao().upsert(row.tags)
			to.getMangaDao().upsert(row.manga, row.tags)
			if (chapters.getValue(id).isNotEmpty() && prior == null) to.getChaptersDao().replaceAll(id, chapters.getValue(id))
			if (saved != null) to.getHistoryDao().upsertForSync(saved)
			stats.getValue(id).forEach { to.getStatsDao().upsert(it) }
			to.getBookmarksDao().upsert(bookmarks.getValue(id))
		}
		for (link in links) to.getFavouritesDao().upsert(link.copy(categoryId = mapped.getValue(link.categoryId.toInt())))
	}
	from.withTransaction {
		check(from.getFavouritesDao().findAllForSync().filter { it.deletedAt == 0L && (it.mangaId in ids || it.categoryId.toInt() in moving) }.toSet() == links.toSet())
		for (id in ids) {
			check(from.getHistoryDao().find(id) == history[id])
			check(from.getStatsDao().findAll(id) == stats[id])
			check(from.getBookmarksDao().findAll(id).toSet() == bookmarks[id]?.toSet())
			from.getBookmarksDao().deleteAll(id)
			from.getStatsDao().deleteForSpaceMove(id)
			from.getTrackLogsDao().deleteForSpaceMove(id)
			from.getTracksDao().delete(id)
			from.getFavouritesDao().delete(id)
			from.getHistoryDao().delete(id)
		}
		for (category in moving) from.getFavouriteCategoriesDao().delete(category.toLong())
	}
}
