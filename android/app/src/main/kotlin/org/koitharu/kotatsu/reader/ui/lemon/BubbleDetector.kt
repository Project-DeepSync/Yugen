// Adapted from Lemon MTL, Copyright 2026 finnuen (Apache-2.0).
// Yugen uses private model files and returns reader-space boxes instead of editor layers.
package org.koitharu.kotatsu.reader.ui.lemon

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal class ComicTextBubbleDetector(private val file: java.io.File, private val scoreThreshold: Float = .4f) {
    private var environment: OrtEnvironment? = null
    private var session: OrtSession? = null

    private fun session(): OrtSession {
        session?.let { return it }
        val env = environment ?: OrtEnvironment.getEnvironment().also { environment = it }
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        return try {
            env.createSession(file.absolutePath, options).also { session = it }
        } finally {
            runCatching { options.close() }
        }
    }


    fun detect(source: Bitmap): List<Box> {
        val graph = session()

        val input = stretch(source)
        val env = environment ?: OrtEnvironment.getEnvironment().also { environment = it }
        OnnxTensor.createTensor(env, input, longArrayOf(1, 3, SIDE.toLong(), SIDE.toLong())).use { tensor ->
            OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(longArrayOf(source.width.toLong(), source.height.toLong())),
                longArrayOf(1, 2),
            ).use { sizes ->
                graph.run(mapOf("images" to tensor, "orig_target_sizes" to sizes)).use { output ->
                    // The graph's outputs are ordered labels, boxes, scores.
                    // `get(name)` returns an Optional, so the positional form is
                    // the one that is an OnnxTensor here.
                    val labels = (output.get(0) as OnnxTensor).longBuffer
                    val boxes = (output.get(1) as OnnxTensor).floatBuffer
                    val scores = (output.get(2) as OnnxTensor).floatBuffer
                    val count = scores.remaining()
                    val labelData = LongArray(count)
                    val boxData = FloatArray(count * 4)
                    val scoreData = FloatArray(count)
                    labels.get(labelData)
                    boxes.get(boxData)
                    scores.get(scoreData)
                    return collect(labelData, boxData, scoreData, source.width, source.height)
                }
            }
        }
    }

    private fun collect(
        labels: LongArray,
        boxes: FloatArray,
        scores: FloatArray,
        pageWidth: Int,
        pageHeight: Int,
    ): List<Box> {
        val hits = ArrayList<Box>(16)
        for (index in scores.indices) {
            if (labels[index] != 0L || scores[index] < scoreThreshold) continue
            val left = boxes[index * 4]
            val top = boxes[index * 4 + 1]
            val right = boxes[index * 4 + 2]
            val bottom = boxes[index * 4 + 3]
            val box = Box(
                left.coerceIn(0f, (pageWidth - 1).toFloat()),
                top.coerceIn(0f, (pageHeight - 1).toFloat()),
                right.coerceIn(1f, pageWidth.toFloat()),
                bottom.coerceIn(1f, pageHeight.toFloat()),
            )
            if (box.width < MIN_EDGE || box.height < MIN_EDGE) continue
            if (hits.any { intersectionOverUnion(it, box) > IOU }) continue

            hits += box
        }
        return hits
    }

    /** The page stretched into [SIDE] x [SIDE], NCHW in 0..1. */
    private fun stretch(source: Bitmap): FloatBuffer {
        val square = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        try {
            Canvas(square).drawBitmap(
                source,
                null,
                RectF(0f, 0f, SIDE.toFloat(), SIDE.toFloat()),
                Paint(Paint.FILTER_BITMAP_FLAG),
            )
            val pixels = IntArray(SIDE * SIDE)
            square.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
            val plane = SIDE * SIDE
            val buffer = FloatBuffer.allocate(3 * plane)
            for (channel in 0..2) {
                val offset = channel * plane
                for (index in 0 until plane) {
                    val color = pixels[index]
                    val value = when (channel) {
                        0 -> (color shr 16) and 0xFF
                        1 -> (color shr 8) and 0xFF
                        else -> color and 0xFF
                    }
                    buffer.put(offset + index, value / 255f)
                }
            }
            return buffer
        } finally {
            square.recycle()
        }
    }

    fun close() {
        runCatching { session?.close() }
        session = null
    }

    private companion object {
        const val SIDE = 640
        const val IOU = 0.5f
        const val MIN_EDGE = 4f
    }
}

/** Intersection over union, used to drop a duplicate declaration of one box. */
private fun intersectionOverUnion(a: Box, b: Box): Float {
    val left = max(a.left, b.left)
    val top = max(a.top, b.top)
    val right = min(a.right, b.right)
    val bottom = min(a.bottom, b.bottom)
    val overlap = max(0f, right - left) * max(0f, bottom - top)
    if (overlap <= 0f) return 0f
    val union = a.width * a.height + b.width * b.height - overlap
    return if (union <= 0f) 0f else overlap / union
}
