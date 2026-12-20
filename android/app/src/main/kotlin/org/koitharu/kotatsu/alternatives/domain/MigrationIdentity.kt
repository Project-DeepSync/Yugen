package org.koitharu.kotatsu.alternatives.domain

import org.koitharu.kotatsu.favourites.data.FavouriteEntity

/** Legacy and imported anime can have an ID different from the current extension hash. */
internal fun libraryIdentity(requested: Long, activeMatches: List<Long>): Long =
	if (requested in activeMatches) requested else activeMatches.singleOrNull() ?: requested

internal fun migratedCategories(
	source: List<FavouriteEntity>,
	destination: List<FavouriteEntity>,
	targetId: Long,
): List<FavouriteEntity> {
	val existing = destination.filter { it.deletedAt == 0L }.associateBy { it.categoryId }
	return source.filter { it.deletedAt == 0L }.map { old ->
		val current = existing[old.categoryId]
		current?.copy(isPinned = current.isPinned || old.isPinned) ?: old.copy(mangaId = targetId)
	}
}
