package org.koitharu.kotatsu.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.home.ui.model.StreamingKind

class StreamingKindTest {
    @Test fun waitsForUnresolvedSource() {
        assertFalse(matchesStreamingKind(null, StreamingKind.ANIME))
        assertFalse(matchesStreamingKind(null, StreamingKind.TV_MOVIES))
    }
    @Test fun honoursMovieTag() {
        assertTrue(matchesStreamingKind(true, StreamingKind.TV_MOVIES))
        assertFalse(matchesStreamingKind(true, StreamingKind.ANIME))
    }
    @Test fun honoursAnimeTag() {
        assertTrue(matchesStreamingKind(false, StreamingKind.ANIME))
        assertFalse(matchesStreamingKind(false, StreamingKind.TV_MOVIES))
    }
}
