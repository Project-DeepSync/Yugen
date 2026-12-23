package org.koitharu.kotatsu.explore.ui.catalogue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeSelectionTest {
    @Test fun trackerAheadOfLocalHistoryAdvances() {
        assertEquals(2, catalogueEpisode(listOf(1f, 2f, 3f), 0, .5f, null, 2).index)
    }
    private val episodes = listOf(1f, 2f, 3f)
    @Test fun startsWithFirstPositiveEpisode() {
        assertEquals(1, catalogueEpisode(listOf(0f, 1f), -1, 0f, null, 0).index)
    }
    @Test fun resumesUnfinishedEpisode() {
        assertEquals(1, catalogueEpisode(episodes, 1, .89f, null, 0).index)
    }
    @Test fun advancesAtPlayerWatchedThreshold() {
        assertEquals(2, catalogueEpisode(episodes, 1, .9f, null, 0).index)
    }
    @Test fun skipsCompletedShows() {
        assertNull(catalogueEpisode(episodes, 2, 1f, null, 0).index)
    }
    @Test fun followsTrackerWhenNoLocalHistory() {
        assertEquals(2, catalogueEpisode(episodes, -1, 0f, null, 2).index)
    }
    @Test fun recoversChangedEpisodeIds() {
        assertEquals(1, catalogueEpisode(episodes, -1, .3f, 2f, 0).index)
    }
    @Test fun seasonResetKeepsPlaybackOrder() {
        assertEquals(2, catalogueEpisode(listOf(1f, 2f, 1f), 1, 1f, null, 0).index)
    }
}
