package org.koitharu.kotatsu.anime

import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HosterApiTest {
    private abstract class HosterOnly : AnimeHttpSource() {
        override suspend fun getHosterList(episode: SEpisode): List<Hoster> = emptyList()
        override suspend fun getVideoList(hoster: Hoster): List<Video> = emptyList()
    }

    private abstract class Both : HosterOnly() {
        override suspend fun getVideoList(episode: SEpisode): List<Video> = emptyList()
    }

    @Test fun skipsLegacyCallForHosterOnlyExtensions() {
        assertTrue(usesHosterApi(HosterOnly::class.java))
    }

    @Test fun keepsExplicitEpisodeResolver() {
        assertFalse(usesHosterApi(Both::class.java))
    }

    @Test fun keepsInheritedLegacyParser() {
        assertFalse(usesHosterApi(AnimeHttpSource::class.java))
    }
}
