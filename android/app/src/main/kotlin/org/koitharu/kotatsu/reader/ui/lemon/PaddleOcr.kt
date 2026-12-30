package org.koitharu.kotatsu.reader.ui.lemon

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.io.File
import java.nio.FloatBuffer
import kotlin.coroutines.CoroutineContext
import kotlin.math.*
import kotlinx.coroutines.ensureActive

/** PP-OCRv5 mobile ONNX exports from RapidAI/RapidOCR v3.10.0 (Apache-2.0).
 * The detector predicts text pixels. Decode each line with its model's embedded alphabet. */
internal class PaddleOcr(private val detectorFile: File, readerFiles: List<File>) : AutoCloseable {
    private val env = OrtEnvironment.getEnvironment()
    private fun session(file: File) = OrtSession.SessionOptions().use {
        it.setIntraOpNumThreads(2)
        env.createSession(file.absolutePath, it)
    }
    private val detector = lazy { session(detectorFile) }
    private val readers = readerFiles.map { Reader(it) }
    private var preferred: Reader? = readers.singleOrNull()
    private inner class Reader(file: File) {
    val reader = lazy { session(file) }
    val alphabet by lazy {
        listOf("") + checkNotNull(reader.value.metadata.customMetadata["character"]).trimEnd('\n').split('\n') + " "
    }

    }

    private fun run(graph: OrtSession, input: FloatArray, w: Int, h: Int): FloatBuffer =
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, h.toLong(), w.toLong())).use { tensor ->
            graph.run(mapOf(graph.inputNames.first() to tensor)).use { (it[0] as OnnxTensor).floatBuffer }
        }

    private fun input(bitmap: Bitmap, detection: Boolean): FloatArray {
        val n = bitmap.width * bitmap.height
        val pixels = IntArray(n)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val data = FloatArray(3*n)
        for (i in pixels.indices) {
            val p = pixels[i]
            val b = Color.blue(p)/255f
            val g = Color.green(p)/255f
            val r = Color.red(p)/255f
            data[i] = if (detection) (b-.485f)/.229f else b*2-1
            data[n+i] = if (detection) (g-.456f)/.224f else g*2-1
            data[2*n+i] = if (detection) (r-.406f)/.225f else r*2-1
        }
        return data
    }

    fun read(page: Bitmap, side: Int, context: CoroutineContext): List<Pair<RectF, String>> {
        val scale = min(1.5f, side.toFloat()/max(page.width,page.height))
        fun dimension(v: Int) = (v*scale/32).roundToInt().coerceAtLeast(1)*32
        val w = dimension(page.width)
        val h = dimension(page.height)
        val small = Bitmap.createScaledBitmap(page,w,h,true)
        val data = try { input(small,true) } finally { if (small !== page) small.recycle() }
        val scores = run(detector.value,data,w,h)
        val boxes = paddleLines(scores, w, h)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val lines = mutableListOf<Pair<RectF,String>>()
        for (region in boxes) {
            context.ensureActive()
            val rect = RectF(region.left*page.width/w,region.top*page.height/h,
                region.right*page.width/w,region.bottom*page.height/h)
            val src = Rect()
            rect.roundOut(src)
            if (!src.intersect(0,0,page.width,page.height)) continue
            val width = (48f*src.width()/src.height()).roundToInt().coerceIn(12,960)
            val padded = max(64, (width+7)/8*8)
            val crop = Bitmap.createBitmap(padded,48,Bitmap.Config.ARGB_8888)
            val values = try {
                crop.eraseColor(Color.GRAY)
                Canvas(crop).drawBitmap(page,src,Rect(0,0,width,48),paint)
                input(crop,false)
            } finally { crop.recycle() }
            fun recognize(r: Reader) = paddleResult(run(r.reader.value, values, padded, 48), r.alphabet)
            val first = preferred
            var best = first?.let { recognize(it) } ?: ("" to 0f)
            var winner = first
            // A wrong alphabet can confidently return just punctuation for Hangul.
            if (first == null || best.second < .80f || best.first.none(Char::isLetter)) {
                for (candidate in readers) {
                    if (candidate === first) continue
                    context.ensureActive()
                    val result = recognize(candidate)
                    val hasLetters = result.first.any(Char::isLetter)
                    val previousHasLetters = best.first.any(Char::isLetter)
                    if (hasLetters && !previousHasLetters || hasLetters == previousHasLetters && result.second > best.second) {
                        best = result
                        winner = candidate
                    }
                }
            }
            val text = best.first
            if (best.second >= .8f && text.count(Char::isLetter) >= 2) preferred = winner
            if (text.isNotBlank()) lines.add(rect to text)
        }
        return lines
    }

    override fun close() {
        if (detector.isInitialized()) detector.value.close()
        for (r in readers) if (r.reader.isInitialized()) r.reader.value.close()
    }
}
