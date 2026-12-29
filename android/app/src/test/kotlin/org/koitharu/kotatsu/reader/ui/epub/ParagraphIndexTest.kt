package org.koitharu.kotatsu.reader.ui.epub

import org.junit.Assert.assertEquals
import org.junit.Test

class ParagraphIndexTest {
    @Test fun splitParagraphKeepsTheChapterBlockAndWholeExcerpt() {
        val text = "Heading\n\nA paragraph that crosses the page.\nFinal"
        val lookup = ParagraphIndex(text)
        assertEquals(text.indexOf("A paragraph"), lookup.start(2))
        assertEquals(2, lookup.block(text.indexOf("page")))
        assertEquals("A paragraph that crosses the page.", lookup.excerpt(2))
        assertEquals(text.indexOf(".") + 1, lookup.end(2))
        assertEquals("Final", lookup.excerpt(3))
    }

    @Test fun emptyLinesAndMissingBlocksHaveNoMarkers() {
        val lookup = ParagraphIndex("First\n  \nNext\n")
        assertEquals(0, lookup.block(0))
        assertEquals(-1, lookup.start(1))
        assertEquals(-1, lookup.start(999))
        assertEquals(-1, lookup.end(1))
        assertEquals("", lookup.excerpt(999))
        assertEquals("", lookup.excerpt(-1))
        assertEquals("", lookup.excerpt(3))
    }
}
