package org.koitharu.kotatsu.reader.ui

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.test.runTest

class LemonPromptTest {
    @Test fun stableIdsAcrossLargePanels() {
        val ids = List(120, LemonPrompt::segmentId)
        assertEquals(ids, ids.sorted())
        assertEquals(120, ids.toSet().size)
        val prompt = LemonPrompt.indexed(listOf("Hello", "World"), "en", "ar")
        assertTrue(prompt.contains("b0000") && prompt.contains("b0001"))
    }

    @Test fun transientServiceFailureRetriedOnce() = runTest {
        var calls = 0
        val text = requestDialogue {
            if (++calls == 1) throw VisionFailure("unavailable", 503)
            "ok"
        }
        assertEquals("ok", text)
        assertEquals(2, calls)
    }

    @Test fun boundedRetriesAndNoReplayOfAmbiguousRequests() = runTest {
        for (failure in listOf(java.net.SocketTimeoutException(), VisionFailure("quota",429),
                VisionFailure("auth",403), VisionFailure("unavailable",503), java.net.ConnectException())) {
            var calls = 0
            val result = runCatching { requestDialogue<String> { calls++; throw failure } }
            assertSame(failure, result.exceptionOrNull())
            assertEquals(if (failure is java.net.ConnectException || (failure as? VisionFailure)?.httpCode == 503) 2 else 1, calls)
        }
    }

    @Test fun indexedArabicKeepsPositionsAndPunctuation() {
        val answer = """{"b0002":"الساعة 5:30.","b0000":"هل أنت بخير؟"}"""
        assertEquals(listOf("هل أنت بخير؟", "", "الساعة 5:30."), LemonPrompt.parseIndexed(answer, 3))
        assertEquals(listOf("", "نعم"), LemonPrompt.parseIndexed("""{"b0000":null,"b0001":"نعم"}""", 2))
        assertTrue(LemonPrompt.indexed(listOf("괜찮아?"), "ko", "ar").contains("Modern Standard Arabic"))
    }

    @Test fun invalidIdsCannotShiftBubbles() {
        for (answer in listOf("""{"b0001":"A","b0002":"B"}""","""{"b0000":"","b0001":null}""","""{"x":"A"}""")) {
            assertThrows(IllegalArgumentException::class.java) { LemonPrompt.parseIndexed(answer, 2) }
        }
    }

    @Test fun preservesDialogueOrderAndTimes() {
        assertEquals(listOf("Hello", "5:30"), LemonPrompt.parse("""["0: Hello","5:30"]""", 2))
        assertTrue(LemonPrompt.build(listOf("A\nB", "C"), "ja", "en", "").endsWith("0: A B\n1: C\n"))
    }

    @Test fun rejectsMissingBlankOrReorderedDialogue() {
        for (answer in listOf("""["A"]""", """["A",""]""", """["1: B","0: A"]""", """["A",null]""")) {
            assertThrows(IllegalArgumentException::class.java) { LemonPrompt.parse(answer, 2) }
        }
    }
}
