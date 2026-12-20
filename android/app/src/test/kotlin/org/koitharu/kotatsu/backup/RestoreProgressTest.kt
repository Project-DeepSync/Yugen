package org.koitharu.kotatsu.backup

import org.junit.Assert.assertSame
import org.junit.Test
import org.koitharu.kotatsu.backup.model.MihonBackupChapter
import org.koitharu.kotatsu.backup.model.MihonBackupHistory
import org.koitharu.kotatsu.backup.model.MihonBackupManga

class RestoreProgressTest {
	private fun entry(number: Int, page: Long = 0, complete: Boolean = false) =
		MihonBackupManga(source = 1, url = "/title", chapters = listOf(
			MihonBackupChapter("/chapter", "Chapter", chapterNumber = number.toFloat(), lastPageRead = page, read = complete)
		))

	@Test fun keepsHistoryWithoutReadFlags() {
		val farther = entry(100).copy(history = listOf(MihonBackupHistory("/chapter", 10)))
		assertSame(farther, restoreWinner(listOf(entry(98, complete = true), farther)))
	}

	@Test fun comparesPartialPagesAndFinishedChapters() {
		val partial = entry(98, 20)
		val finished = entry(98, complete = true)
		assertSame(partial, restoreWinner(listOf(entry(98, 10), partial)))
		assertSame(finished, restoreWinner(listOf(partial, finished)))
	}

	@Test fun unstartedTitleDoesNotDisplaceCheckpoint() {
		val started = entry(1, 2)
		assertSame(started, restoreWinner(listOf(entry(200), started)))
	}
}
