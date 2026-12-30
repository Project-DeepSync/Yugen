package org.koitharu.kotatsu.details.ui.scrobbling

import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblingInfo

internal fun List<ScrobblingInfo>.progressGroups() = groupBy { it.mangaId to it.chapter }.values.toList()

/** Reject a stale editor after a relink or a progress refresh, without depending on list order. */
internal fun List<ScrobblingInfo>.stillMatches(current: List<ScrobblingInfo>, mangaId: Long): Boolean =
	isNotEmpty() && all { target ->
		target.mangaId == mangaId && target.chapter == first().chapter && current.any {
			it.mangaId == mangaId && it.scrobbler == target.scrobbler &&
				it.targetId == target.targetId && it.chapter == target.chapter
		}
	}
