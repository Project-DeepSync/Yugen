package org.koitharu.kotatsu.scrobbling.common.domain

import org.koitharu.kotatsu.scrobbling.common.data.ScrobblingEntity
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblingInfo

/** A failed or stale remote request must leave the user's local link in place. */
internal suspend fun removeTrackerBinding(
	info: ScrobblingInfo,
	entry: ScrobblingEntity?,
	remote: Boolean,
	removeRemote: suspend (ScrobblingEntity) -> Unit,
	unlink: suspend (Long) -> Unit,
) {
	check(entry != null && entry.scrobbler == info.scrobbler.id &&
		entry.mangaId == info.mangaId && entry.targetId == info.targetId) {
		"Tracker entry changed. Reopen the tracker and try again."
	}
	if (remote) removeRemote(entry)
	unlink(info.mangaId)
}
