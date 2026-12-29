package org.koitharu.kotatsu.reader.ui

import org.junit.Assert.*
import org.junit.Test

class ComicTranslatorTest {
    @Test fun localizedLanguageCodes() {
        assertEquals("zh-Hant", serviceLanguage(ComicEngine.MICROSOFT, "zh-TW", true))
        assertEquals("zh-Hans", serviceLanguage(ComicEngine.MICROSOFT, "zh", false))
        assertEquals("zh", serviceLanguage(ComicEngine.CAIYUN, "zh", false))
        assertEquals("zh-Hant", serviceLanguage(ComicEngine.CAIYUN, "zh-TW", true))
        assertEquals("ZH", serviceLanguage(ComicEngine.DEEPL, "zh-TW", false))
        assertEquals("ZH-HANT", serviceLanguage(ComicEngine.DEEPL, "zh-TW", true))
        assertEquals("EN-US", serviceLanguage(ComicEngine.DEEPL, "en", true))
        assertEquals("EN", serviceLanguage(ComicEngine.DEEPL, "en", false))
    }

    @Test fun separateKeySlots() {
        val names = ComicEngine.entries.filter { it.keyed }.map { it.secret }
        assertEquals(3, names.distinct().size)
        assertTrue(names.all { it.matches(Regex("[a-z0-9_]+")) })
    }
}
