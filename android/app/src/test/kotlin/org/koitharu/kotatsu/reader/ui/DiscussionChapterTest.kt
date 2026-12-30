package org.koitharu.kotatsu.reader.ui

import org.junit.Assert.*
import org.junit.Test
import org.koitharu.kotatsu.core.model.LocalMangaSource
import org.koitharu.kotatsu.core.model.MissingMangaSource
import org.koitharu.kotatsu.parsers.model.MangaChapter

class DiscussionChapterTest {
    private fun chapter(n: Int) = MangaChapter(
        id = 9000L + n, title = "Chapter $n", number = n.toFloat(), volume = 0,
        url = "/series/chapter/$n", scanlator = null, uploadDate = 0L, branch = null,
        source = MissingMangaSource("TEST"),
    )

    @Test fun partialDownloadMatchesOnlineThread() {
        val index = (48..60).map(::chapter)
        val local = index.last().copy(source = LocalMangaSource, url = "file:///book.zip#13")
        for (chapters in listOf(index, (1..75).map(::chapter))) {
            val match = requireNotNull(local.discussionChapter(chapters))
            assertEquals("/series/chapter/60", match.url)
            assertEquals(60f, match.discussionNumber)
            assertSame(match, match.discussionChapter(null))
        }
    }

    @Test fun missingIdNeverFallsBackToPositionOrNumber() {
        val local = chapter(60).copy(source = LocalMangaSource)
        assertNull(local.discussionChapter(listOf(chapter(48).copy(number = 60f))))
        assertNull(local.discussionChapter(null))
        assertNull(local.discussionChapter(listOf(local)))
    }

    @Test fun preservesFractionalNumbersAndOmitsUnknownNumbers() {
        assertEquals(60.5f, chapter(60).copy(number = 60.5f).discussionNumber)
        assertNull(chapter(0).discussionNumber)
    }
}
