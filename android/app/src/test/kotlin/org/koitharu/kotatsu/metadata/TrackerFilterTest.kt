package org.koitharu.kotatsu.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerFilterTest {
	@Test fun detailsTagKeepsExactNameEvenWhenUnknown() {
		val filter = DiscoverFilters(include = setOf("New tracker tag"), isTrackerTag = true)
		assertTrue(filter.query.isEmpty())
		assertTrue(filter.aniListGenres.isEmpty())
		assertEquals(filter.include, filter.aniListTags)
	}

	@Test fun genreIsNeverReinterpretedAsATag() {
		val filter = DiscoverFilters(include = setOf("Harem"), isTrackerTag = false)
		assertTrue(filter.aniListTags.isEmpty())
		assertEquals(filter.include, filter.aniListGenres)
		assertEquals(setOf("Female Harem"), filter.copy(isTrackerTag = null).aniListTags)
	}
}
