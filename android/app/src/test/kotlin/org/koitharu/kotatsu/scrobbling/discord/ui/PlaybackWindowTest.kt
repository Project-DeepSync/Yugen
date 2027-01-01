package org.koitharu.kotatsu.scrobbling.discord.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackWindowTest {
    @Test fun adjustsForSpeedAndSeek() {
        assertEquals(8000L..14000L, playbackWindow(10000, 2000, 6000, 1f))
        assertEquals(9000L..12000L, playbackWindow(10000, 2000, 6000, 2f))
        assertEquals(6000L..12000L, playbackWindow(10000, 4000, 6000, 1f))
    }

    @Test fun skipsUnknownDurationAndInvalidClocks() {
        assertNull(playbackWindow(10000, 2000, -1, 1f))
        assertNull(playbackWindow(10000, 6000, 6000, 1f))
        assertNull(playbackWindow(10000, 2000, 6000, Float.NaN))
    }
}
