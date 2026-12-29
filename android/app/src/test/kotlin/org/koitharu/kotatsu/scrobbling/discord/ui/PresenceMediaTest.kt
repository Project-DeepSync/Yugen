package org.koitharu.kotatsu.scrobbling.discord.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PresenceMediaTest {
    @Test fun allMediaUsePlayingCard() {
        PresenceMedia.entries.forEach { assertEquals(0, it.activityType) }
    }

    @Test fun readingUsesFormatBeforeLayout() {
        assertEquals("Reading Manga · Chapter 2", PresenceMedia.reading(false, true, listOf("manga")).state("Chapter 2"))
        assertEquals("Reading Webtoon", PresenceMedia.reading(false, false, listOf("webtoon")).label)
        assertEquals("Reading Webtoon", PresenceMedia.reading(false, true, emptyList()).label)
        assertEquals("Reading Novel", PresenceMedia.reading(true, true, emptyList()).label)
    }

    @Test fun videoUsesSourceAndFormatBeforeEpisodeCount() {
        assertEquals("Watching Anime · Episode 4", PresenceMedia.watching(false, 1, emptyList()).state("Episode 4"))
        assertEquals("Watching Movie", PresenceMedia.watching(true, 1, emptyList()).state("Episode 1"))
        assertEquals("Watching Show", PresenceMedia.watching(true, 1, listOf("series")).label)
        assertEquals("Watching Movie", PresenceMedia.watching(true, 2, listOf("film")).label)
        assertEquals("Watching Show", PresenceMedia.watching(true, 8, emptyList()).label)
    }
}
