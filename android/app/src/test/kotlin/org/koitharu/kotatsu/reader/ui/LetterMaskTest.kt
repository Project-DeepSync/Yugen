package org.koitharu.kotatsu.reader.ui

import org.junit.Assert.*
import org.junit.Test

class LetterMaskTest {
    @Test fun enclosedBalloon() {
        val page = IntArray(100*100) { -1 }
        for (i in 10..89) {
            page[1000+i] = 0
            page[8900+i] = 0
            page[i*100+10] = 0
            page[i*100+89] = 0
        }
        for (y in 35..55) page[y*100+45] = 0
        val mask = letterMask(page,100,0,0,100,100)
        assertTrue(mask[4545])
        assertTrue(mask[4546])
        assertFalse(mask[1045])
        assertFalse(mask[4589])
        assertFalse(mask[3020])
    }

    @Test fun croppedOutlineAndInvertedLetters() {
        for (paper in listOf(0,-1)) {
            val page = IntArray(70*50) { paper }
            for (i in 0..25) page[i*70+12] = paper.inv()
            for (i in 20..31) page[i*70+26] = paper.inv()
            val mask = letterMask(page,70,10,10,40,25)
            assertFalse(mask[10*40+2])
            assertTrue(mask[12*40+16])
        }
    }

    @Test fun edgeCrops() {
        for (w in 1..5) for (h in 1..5) {
            val mask = letterMask(IntArray(w*h) { if (it%2 == 0) -1 else 0 },w,0,0,w,h)
            assertFalse(mask.any { it })
        }
    }
}
