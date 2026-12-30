package org.koitharu.kotatsu.reader.ui

import org.koitharu.kotatsu.core.prefs.*
import java.io.File
import java.nio.FloatBuffer
import java.util.Locale
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
import org.junit.Assert.*
import org.junit.Test
import org.koitharu.kotatsu.reader.ui.lemon.*

class ComicPageToolsTest {
    @Test fun nestedArchiveEntry() {
        val file = File.createTempFile("local", ".cbz")
        try {
            val name = "Capítulo 1/01 #.png"
            ZipOutputStream(file.outputStream()).use {
                it.putNextEntry(ZipEntry(name))
                it.write(byteArrayOf(1,2,3))
                it.closeEntry()
            }
            assertArrayEquals(byteArrayOf(1,2,3), readComicEntry(file.path,name) { it.readBytes() })
            assertThrows(IllegalArgumentException::class.java) { readComicEntry(file.path,"missing") { it.readBytes() } }
        } finally { file.delete() }
    }

    @Test fun spanishEvidence() {
        assertTrue(spanishPanel(listOf("¿Qué?", "Sí")))
        assertTrue(spanishPanel(listOf("NO TENGO", "NADA")))
        assertFalse(spanishPanel(listOf("안녕하세요", "NO")))
        assertFalse(spanishPanel(listOf("This is English")))
        assertTrue(sameLettering(" ¡Hola! ", "HOLA"))
        assertFalse(sameLettering("Buenos días", "Good morning"))
    }

    @Test fun lettering() {
        assertEquals("¿Cómo? ¡Bien!", ComicCase.SENTENCE.format("¿CÓMO? ¡BIEN!", false, Locale.ROOT))
        assertEquals("YES", ComicCase.ORIGINAL.format("Yes", allCaps("SÍ"), Locale.ROOT))
    }

    @Test fun repeatedCharactersAndSpaces() {
        val raw = listOf(1,1,0,1,2,1).flatMap { n -> List(3) { if (it == n) 1f else 0f } }.toFloatArray()
        assertEquals("aa a", decodePaddle(FloatBuffer.wrap(raw), listOf("", "a", " ")))
        assertEquals(Model.PADDLE_LATIN, Model.paddle("es"))
        assertEquals(Model.PADDLE_CJK, Model.paddle("zh-TW"))
        assertEquals(Model.PADDLE_KOREAN, Model.paddle("ko"))
    }

    @Test fun automaticPaddleModels() {
        assertEquals(listOf(Model.PADDLE_LATIN, Model.PADDLE_KOREAN, Model.PADDLE_CJK), Model.paddleModels("auto"))
        assertEquals(listOf(Model.PADDLE_LATIN), Model.paddleModels("es"))
        assertNull(Model.paddleModels("unknown"))
    }

    @Test fun translateBarPlacement() {
        val item = ReaderBars.DEFAULT.single { it.control == ReaderControl.TRANSLATE }
        assertTrue(item.isShown)
        assertEquals(ReaderBarSlot.TOP_END, item.slot)
        val previous = ReaderBars.DEFAULT - item
        val updated = ReaderBars.withMissingControls(previous)
        assertEquals(previous, updated.filterNot { it.control == ReaderControl.TRANSLATE })
        assertFalse(updated.single { it.control == ReaderControl.TRANSLATE }.isShown)
        val moved = previous + item.copy(slot = ReaderBarSlot.BOTTOM_START)
        assertEquals(moved, ReaderBars.parse(ReaderBars.serialize(moved), ReaderControl::valueOf, ReaderBarSlot::valueOf))
    }

    @Test fun separateLines() {
        val pixels = FloatArray(64*60)
        for (y in 0..5) for (x in 0..25) {
            pixels[y*64+x]=.9f
            pixels[(y+32)*64+x]=.85f
        }
        val boxes = paddleLines(FloatBuffer.wrap(pixels),64,60)
        assertEquals(2,boxes.size)
        assertEquals(0f,boxes.first().top,0f)
        assertTrue(boxes.last().top > boxes.first().bottom)
    }
}
