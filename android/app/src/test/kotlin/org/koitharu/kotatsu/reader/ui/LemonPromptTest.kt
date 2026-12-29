package org.koitharu.kotatsu.reader.ui

import org.junit.Assert.*
import org.junit.Test

class LemonPromptTest {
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
