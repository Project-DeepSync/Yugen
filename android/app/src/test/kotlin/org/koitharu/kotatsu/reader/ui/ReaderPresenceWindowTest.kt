package org.koitharu.kotatsu.reader.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderPresenceWindowTest {
    @Test fun readingSurvivesAutosaveAndWakesAfterIdle() = runTest {
        val changes = mutableListOf<Boolean>()
        val window = ReaderPresenceWindow(this) { changes.add(it) }
        window.start()
        advanceTimeBy(11_000)
        window.interact()
        advanceTimeBy(299_999)
        assertEquals(listOf(true), changes)
        advanceTimeBy(1)
        runCurrent()
        window.interact()
        window.stop()
        assertEquals(listOf(true, false, true, false), changes)
    }

    @Test fun stoppedReaderCannotWakeAndOldTimeoutCannotClearRestart() = runTest {
        val changes = mutableListOf<Boolean>()
        val window = ReaderPresenceWindow(this) { changes.add(it) }
        window.start()
        advanceTimeBy(30_000)
        window.stop()
        window.interact()
        window.start()
        advanceTimeBy(275_000)
        assertEquals(listOf(true, false, true), changes)
        window.stop()
    }
}
