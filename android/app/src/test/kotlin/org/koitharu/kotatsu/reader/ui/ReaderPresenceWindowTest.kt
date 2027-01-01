package org.koitharu.kotatsu.reader.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderPresenceWindowTest {
    @Test fun handsFreeReadingSurvivesIdleUntilStopped() = runTest {
        val changes = mutableListOf<Boolean>()
        val window = ReaderPresenceWindow { changes.add(it) }
        window.start()
        advanceTimeBy(20 * 60_000L)
        runCurrent()
        assertEquals(listOf(true), changes)
        window.stop()
        assertEquals(listOf(true, false), changes)
    }

    @Test fun stopAndRestartAreIdempotent() = runTest {
        val changes = mutableListOf<Boolean>()
        val window = ReaderPresenceWindow { changes.add(it) }
        window.start()
        advanceTimeBy(30_000)
        window.stop()
        window.stop()
        window.start()
        window.start()
        advanceTimeBy(275_000)
        assertEquals(listOf(true, false, true), changes)
        window.stop()
    }
}
