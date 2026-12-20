package org.koitharu.kotatsu.backup

import org.koitharu.kotatsu.backup.model.MihonBackupManga

/** Compare the checkpoint the importer will actually restore, including partially read chapters. */
internal fun restoreWinner(entries: List<MihonBackupManga>): MihonBackupManga {
	data class Position(val chapter: Float, val complete: Boolean, val page: Long, val readCount: Int)
	val positions = entries.map { entry ->
		val latest = entry.history.filter { it.lastRead > 0 }.maxByOrNull { it.lastRead }
		val chapter = entry.chapters.find { it.url == latest?.url }
			?: entry.chapters.filter { it.read || it.lastPageRead > 0 }
				.maxWithOrNull(compareBy({ -it.sourceOrder }, { it.chapterNumber }))
		entry to Position(chapter?.chapterNumber ?: -1f, chapter?.read == true,
			chapter?.lastPageRead ?: 0L, entry.chapters.count { it.read })
	}
	return positions.maxWith(compareBy({ it.second.chapter }, { it.second.complete },
		{ it.second.page }, { it.second.readCount })).first
}
