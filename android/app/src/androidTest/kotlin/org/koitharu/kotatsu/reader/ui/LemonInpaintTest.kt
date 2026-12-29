package org.koitharu.kotatsu.reader.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class LemonInpaintTest {
    @Test fun freshDownloadAndResume() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("lemonDownload") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = java.io.File(context.cacheDir, "lemon-test-" + System.nanoTime())
        check(dir.mkdir())
        try {
            runBlocking {
                val http = OkHttpClient()
                for (model in org.koitharu.kotatsu.reader.ui.lemon.Model.entries) {
                    val file = LemonInpaint.download(dir, http, model)
                    assertTrue(LemonInpaint.valid(file, model))
                    if (model == org.koitharu.kotatsu.reader.ui.lemon.Model.OCR) {
                        val part = java.io.File(dir, file.name + ".part")
                        check(file.renameTo(part))
                        java.io.RandomAccessFile(part, "rw").use { it.setLength(model.bytes / 2) }
                        val resumed = LemonInpaint.download(dir, http, model)
                        assertTrue(LemonInpaint.valid(resumed, model))
                        assertTrue(!part.exists())
                    }
                }
            }
        } finally { dir.deleteRecursively() }
    }

    @Test fun restoresSyntheticLetteringWithoutChangingOriginal() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("lemonModel") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val page = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        page.eraseColor(Color.WHITE)
        for (x in 233..237) for (y in 220..249) page.setPixel(x, y, Color.BLACK)
        runBlocking {
            LemonInpaint.prepare(context.noBackupFilesDir, OkHttpClient()).use { engine ->
                val box = RectF(227f,217f,243f,253f)
                for (y in 217..252) page.setPixel(255, y, Color.BLACK)
                val flat = engine.repair(page, listOf(box)).single()
                assertEquals(1, flat.width)
                assertTrue(box.width() > 16f && box.right <= 255f)
                assertEquals(Color.WHITE, flat.getPixel(0,0))
                page.setPixel(227,217,Color.BLACK)
                val patch = engine.repair(page, listOf(RectF(227f,217f,243f,253f))).single()
                assertEquals(16, patch.width)
                assertTrue(Color.red(patch.getPixel(8,13)) > 200)
                assertEquals(Color.BLACK, page.getPixel(235,230))
            }
        }
    }

    @Test fun detectsAndReadsJapaneseOnDevice() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("lemonModel") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val page = Bitmap.createBitmap(640, 800, Bitmap.Config.ARGB_8888)
        page.eraseColor(Color.LTGRAY)
        val canvas = android.graphics.Canvas(page)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.BLACK
        canvas.drawOval(140f, 75f, 500f, 725f, paint)
        paint.color = Color.WHITE
        canvas.drawOval(145f, 80f, 495f, 720f, paint)
        paint.color = Color.BLACK
        paint.textSize = 66f
        "こんにちは".forEachIndexed { i, ch -> canvas.drawText(ch.toString(), 287f, 280f+i*76, paint) }
        runBlocking {
            org.koitharu.kotatsu.reader.ui.lemon.LemonReader.prepare(context.noBackupFilesDir, OkHttpClient(), true) {}.use { reader ->
                val words = reader.read(page, emptyList())
                assertTrue(words.toString(), words.any { "こんに" in it.second })
            }
        }
    }
}
