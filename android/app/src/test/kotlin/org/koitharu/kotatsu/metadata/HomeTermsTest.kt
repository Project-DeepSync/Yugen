package org.koitharu.kotatsu.metadata

import org.junit.Assert.*
import org.junit.Test

class HomeTermsTest {
    @Test fun haremTagsAreDistinct() {
        assertTrue(DiscoverTags.options("harem", emptySet(), false, 24).containsAll(
            listOf("Female Harem", "Male Harem", "Mixed Gender Harem")))
        assertFalse(matchesHomeTerms(listOf("Mixed Gender Harem"), setOf("Female Harem"), emptySet(), false))
        assertEquals("Female Harem", DiscoverTags.find("Harem")?.anilist)
    }
    @Test fun hidesFlaggedTitlesAndAdultTags() {
        assertFalse(matchesHomeTerms(emptyList(), emptySet(), emptySet(), true, true))
        assertFalse(matchesHomeTerms(listOf("Hentai"), emptySet(), emptySet(), true))
        assertTrue(matchesHomeTerms(listOf("Hentai"), emptySet(), emptySet(), false))
        assertTrue(DiscoverTags.options("", emptySet(), false, 500).none { it in adultTags })
    }
    @Test fun genresAndTagsUseTheSameRules() {
        val terms = listOf("Action", "Time Loop")
        assertTrue(matchesHomeTerms(terms, terms.toSet(), emptySet(), true))
        assertFalse(matchesHomeTerms(terms, setOf("Action"), setOf("Time Loop"), true))
    }
}
