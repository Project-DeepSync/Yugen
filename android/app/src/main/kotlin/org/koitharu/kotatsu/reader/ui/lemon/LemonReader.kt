package org.koitharu.kotatsu.reader.ui.lemon

import android.graphics.Bitmap
import android.graphics.RectF
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.koitharu.kotatsu.reader.ui.LemonInpaint

internal class LemonReader private constructor(
    private val text: AnimeTextDetector?,
    private val balloons: ComicTextBubbleDetector,
    private val ocr: CharSpotOcr?,
    private val paddle: PaddleOcr?,
) : AutoCloseable {
    companion object {
        suspend fun prepare(dir: File, client: OkHttpClient, japanese: Boolean, paddleModel: List<Model>?, status: (String) -> Unit): LemonReader {
            suspend fun file(model: Model): File {
                status("Preparing " + when (model) {
                    Model.TEXT -> "AnimeText"
                    Model.BUBBLE -> "bubble detection"
                    Model.OCR, Model.VOCAB -> "CharSpot OCR"
                    else -> "PaddleOCR"
                } + "…")
                return LemonInpaint.download(dir, client, model)
            }
            // Only CharSpot consumes AnimeText boxes. ML Kit supplies its own bounds.
            val detector = if (japanese) AnimeTextDetector(file(Model.TEXT)) else null
            val bubble = file(Model.BUBBLE)
            val reader = if (japanese) {
                val weights = file(Model.OCR)
                val vocab = file(Model.VOCAB)
                CharSpotOcr(weights, vocab)
            } else null
            val paddle = paddleModel?.let { PaddleOcr(file(Model.PADDLE_DETECT), it.map { model -> file(model) }) }
            return LemonReader(detector, ComicTextBubbleDetector(bubble), reader, paddle)
        }
    }

    private fun Box.rect() = RectF(left, top, right, bottom)

    suspend fun read(page: Bitmap, local: List<Pair<RectF, String>>, detectionSide: Int, promotion: Regex): List<Pair<RectF, String>> =
        withContext(Dispatchers.Default) {
            val context = currentCoroutineContext()
            synchronized(this@LemonReader) {
                context.ensureActive()
                val words = mutableListOf<Pair<RectF, String>>()
                if (paddle != null) words.addAll(paddle.read(page, detectionSide, context))
                if (ocr != null) {
                    for (box in checkNotNull(text).detect(page)) {
                        context.ensureActive()
                        val area = box.rect()
                        val value = ocr.read(page, box)
                        if (value.any(Char::isLetterOrDigit)) words.add(area to value)
                    }
                }
                // Local OCR supplements missed regions, never overwrites a CharSpot result.
                for ((area, line) in local) {
                    if (words.none { (existing, _) ->
                            val overlap = RectF(existing)
                            overlap.intersect(area) && overlap.width() * overlap.height() >
                                .40f * minOf(existing.width() * existing.height(), area.width() * area.height())
                        }) words.add(area to line)
                }
                words.removeAll { promotion.containsMatchIn(it.second) }
                // Balloon detection is only used to group multiple text blocks.
                if (words.size < 2) return@synchronized words
                context.ensureActive()
                val frames = balloons.detect(page).map { it.rect() }.sortedBy { it.width() * it.height() }
                fun owner(r: RectF) = frames.indexOfFirst { it.contains(r.centerX(), r.centerY()) }
                val result = mutableListOf<Pair<RectF, String>>()
                for ((id, group) in words.groupBy { owner(it.first) }) {
                    if (id < 0 || group.size == 1) {
                        result.addAll(group)
                        continue
                    }
                    val bounds = RectF(group.first().first)
                    group.forEach { bounds.union(it.first) }
                    val frame = frames[id]
                    if (bounds.width() > frame.width() * 1.1f || bounds.height() > frame.height() * 1.1f) {
                        result.addAll(group)
                        continue
                    }
                    val ordered = if (ocr != null) group.sortedByDescending { it.first.centerX() }
                        else group.sortedBy { it.first.top }
                    result.add(bounds to ordered.joinToString(if (ocr != null) "" else " ") { it.second })
                }
                result
            }
        }

    @Synchronized override fun close() {
        text?.close()
        balloons.close()
        ocr?.close()
        paddle?.close()
    }
}
