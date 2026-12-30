// Adapted from Lemon MTL InpaintEngine, Copyright 2026 finnuen, Apache-2.0.
// Yugen groups OCR rectangles in reader coordinates and retains only the repaired patches.
package org.koitharu.kotatsu.reader.ui

import org.koitharu.kotatsu.reader.ui.lemon.Model
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.nio.FloatBuffer
import java.security.MessageDigest

internal class LemonInpaint(private val model: File) : AutoCloseable {
    companion object {
        private const val SIDE = 512
        private const val PLANE = SIDE * SIDE
        private val lock = Mutex()

        suspend fun prepare(dir: File, client: OkHttpClient) = LemonInpaint(download(dir, client, Model.REPAIR))

        suspend fun download(dir: File, client: OkHttpClient, model: Model,
            progress: (Long) -> Unit = {},
        ): File = withContext(Dispatchers.IO) {
            lock.withLock {
                val file = File(dir, model.filename)
                if (valid(file, model)) return@withLock file
                val temp = File(dir, model.filename + ".part")
                val hosts = if (model.path != null) listOf(
                    "https://www.modelscope.cn/models/RapidAI/RapidOCR/resolve/v3.10.0/onnx/PP-OCRv5/${model.path}/",
                ) else listOf(
                    "https://huggingface.co/finnuen/lemon-mtl-models/resolve/main/",
                    "https://github.com/finnuen/lemon-mtl-models/releases/download/models/",
                )
                val http = client.newBuilder().readTimeout(18, java.util.concurrent.TimeUnit.SECONDS).build()
                for (attempt in 0..3) {
                    ensureActive()
                    if (temp.length() >= model.bytes) {
                        if (valid(temp, model) && temp.renameTo(file)) return@withLock file
                        temp.delete()
                    }
                    val offset = temp.length()
                    val request = Request.Builder().url(hosts[attempt % hosts.size] + file.name)
                        .header("Accept-Encoding", "identity").apply {
                            if (offset > 0) header("Range", "bytes=$offset-")
                        }.build()
                    val call = http.newCall(request)
                    val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                        try { awaitCancellation() } finally { call.cancel() }
                    }
                    try {
                        call.execute().use { response ->
                            val append = response.code == 206 &&
                                response.header("Content-Range")?.startsWith("bytes $offset-") == true
                            if (!append && response.code != 200) {
                                if (response.code == 416) temp.delete()
                                throw java.io.IOException("Model HTTP ${response.code}")
                            }
                            val input = response.body.byteStream()
                            java.io.FileOutputStream(temp, append).use { output ->
                                val bytes = ByteArray(65536)
                                var total = if (append) offset else 0L
                                while (true) {
                                    ensureActive()
                                    val n = input.read(bytes)
                                    if (n < 0) break
                                    total += n
                                    if (total > model.bytes) throw java.io.IOException("Unexpected size")
                                    output.write(bytes, 0, n)
                                    progress(total)
                                }
                            }
                        }
                        if (!valid(temp, model)) {
                            if (temp.length() >= model.bytes) temp.delete()
                            throw java.io.IOException("Incomplete or corrupt model")
                        }
                        if (!temp.renameTo(file)) throw java.io.IOException("Cannot store model")
                        return@withLock file
                    } catch (e: java.io.IOException) {
                        ensureActive()
                        if (attempt == 3) throw e
                    } finally { watcher.cancel() }
                    delay(500L * (attempt + 1))
                }
                error("Model unavailable")
            }
        }

        internal fun valid(file: File, model: Model): Boolean {
            if (file.length() != model.bytes) return false
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val bytes = ByteArray(65536)
                while (true) {
                    val n = input.read(bytes)
                    if (n < 0) break
                    digest.update(bytes, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) } == model.hash
        }
    }

    private var session: OrtSession? = null

    // A single native session per reading run. Never close while a tile is being processed.
    @Synchronized override fun close() {
        session?.close()
        session = null
    }

    suspend fun repair(page: Bitmap, regions: List<RectF>): List<Bitmap> = withContext(Dispatchers.Default) {
        val output = arrayOfNulls<Bitmap>(regions.size)
        val remaining = mutableListOf<Int>()
        val pixelsOnPage = IntArray(page.width * page.height)
        page.getPixels(pixelsOnPage, 0, page.width, 0, 0, page.width, page.height)
        for ((index, box) in regions.withIndex()) {
            ensureActive()
            val white = plainBalloon(pixelsOnPage, page.width, page.height, box, regions)
            if (white == null) remaining.add(index) else output[index] = white
        }
        while (remaining.isNotEmpty()) {
            ensureActive()
            val first = regions[remaining.first()]
            // Batch nearby repairs. A dense manga band needs one inference instead of
            // running a mostly empty 512px tile for each balloon.
            val coverage = RectF(first)
            for (i in remaining) {
                val union = RectF(coverage).apply { union(regions[i]) }
                if (maxOf(union.width(), union.height()) <= 1440f) coverage.set(union)
            }
            val side = maxOf(512f, maxOf(coverage.width(), coverage.height()) + 48f)
            val left = (coverage.centerX() - side / 2).coerceIn(minOf(0f, page.width - side), maxOf(0f, page.width - side))
            val top = (coverage.centerY() - side / 2).coerceIn(minOf(0f, page.height - side), maxOf(0f, page.height - side))
            val tile = RectF(left, top, left + side, top + side)
            val group = remaining.filter { it == remaining.first() || tile.contains(regions[it]) }
            val factor = SIDE / side
            val boxes = group.map { index ->
                val r = regions[index]
                Rect(((r.left-left)*factor).toInt().coerceIn(0, SIDE-1),
                    ((r.top-top)*factor).toInt().coerceIn(0, SIDE-1),
                    kotlin.math.ceil((r.right-left)*factor).toInt().coerceIn(1, SIDE),
                    kotlin.math.ceil((r.bottom-top)*factor).toInt().coerceIn(1, SIDE))
            }
            val masks = boxes.map { box ->
                Rect(box).apply {
                    // Detect letters with a margin so edge-touching glyphs are not
                    // classified as balloon borders. Output stays clipped to the OCR box.
                    inset(-3, -3)
                    intersect(0, 0, SIDE, SIDE)
                }
            }
            val pixels = runTile(page, tile, masks)
            group.forEachIndexed { i, index ->
                val r = boxes[i]
                output[index] = Bitmap.createBitmap(pixels, r.top * SIDE + r.left, SIDE,
                    r.width().coerceAtLeast(1), r.height().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            }
            remaining.removeAll(group.toSet())
        }
        output.requireNoNulls().toList()
    }

    // Only bypass neural repair inside flat white balloons with a clean perimeter.
    // Stop expansion before adjacent lettering, artwork or the edge of another box.
    private fun plainBalloon(pixels: IntArray, width: Int, height: Int, area: RectF, others: List<RectF>): Bitmap? {
        val r = Rect()
        area.roundOut(r)
        if (!r.intersect(0, 0, width, height) || r.width() < 5 || r.height() < 5) return null
        fun white(x: Int, y: Int): Boolean {
            val color = pixels[y * width + x]
            return Color.red(color) >= 244 && Color.green(color) >= 244 && Color.blue(color) >= 244
        }
        val mask = letterMask(pixels, width, r.left, r.top, r.width(), r.height())
        // A white perimeter alone does not guarantee a blank interior.
        var framed = false
        for (y in r.top until r.bottom) for (x in r.left until r.right) {
            if (!white(x,y) && !mask[(y-r.top)*r.width()+x-r.left]) framed = true
        }
        if (framed) {
            // A framed white caption can skip the model too. Only paint the glyphs
            // when their entire outer margin is white, leaving the frame transparent.
            if (!mask.any { it }) return null
            val w = r.width()
            for (i in mask.indices) if (mask[i]) {
                val x = i % w
                val y = i / w
                if (x == 0 || x == w-1 || y == 0 || y == r.height()-1) return null
                for (dy in -1..1) for (dx in -1..1) {
                    if (!mask[i+dy*w+dx] && !white(r.left+x+dx, r.top+y+dy)) return null
                }
            }
            area.set(r)
            val overlay = IntArray(mask.size) { if (mask[it]) Color.WHITE else Color.TRANSPARENT }
            return Bitmap.createBitmap(overlay, w, r.height(), Bitmap.Config.ARGB_8888)
        }
        fun clearColumn(x: Int) = (r.top until r.bottom).all { white(x,it) }
        fun free(x: Int) = others.none {
            it !== area && it.left <= x && it.right >= x && it.top < r.bottom && it.bottom > r.top
        }
        val extra = ((r.height() * 1.2f - r.width()) / 2).toInt().coerceIn(0, width / 18)
        for (i in 0 until extra) {
            if (r.left <= 2 || !free(r.left-1) || !clearColumn(r.left-1)) break
            r.left--
        }
        for (i in 0 until extra) {
            if (r.right >= width-2 || !free(r.right) || !clearColumn(r.right)) break
            r.right++
        }
        area.set(r)
        return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    }

    @Synchronized private fun runTile(page: Bitmap, tile: RectF, boxes: List<Rect>): IntArray {
        val env = OrtEnvironment.getEnvironment()
        val graph = session ?: OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            env.createSession(model.absolutePath, options).also { session = it }
        }
        val pixels = IntArray(PLANE)
        val bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(SIDE / tile.width(), SIDE / tile.height())
        canvas.translate(-tile.left, -tile.top)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        paint.shader = BitmapShader(page, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        canvas.drawRect(tile, paint)
        bitmap.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
        bitmap.recycle()
        val rgb = FloatArray(PLANE * 3)
        val hole = FloatArray(PLANE)
        for (i in pixels.indices) {
            rgb[i] = Color.red(pixels[i]) / 255f
            rgb[PLANE+i] = Color.green(pixels[i]) / 255f
            rgb[2*PLANE+i] = Color.blue(pixels[i]) / 255f
        }
        for (r in boxes) {
            val mask = letterMask(pixels, SIDE, r.left, r.top, r.width(), r.height())
            for (i in mask.indices) if (mask[i]) {
                hole[(r.top + i / r.width()) * SIDE + r.left + i % r.width()] = 1f
            }
        }
        // Outside lettering leave the original full-resolution page visible, even on scaled tiles.
        pixels.fill(Color.TRANSPARENT)
        if (hole.none { it != 0f }) return pixels
        OnnxTensor.createTensor(env, FloatBuffer.wrap(rgb), longArrayOf(1,3,512,512)).use { image ->
            OnnxTensor.createTensor(env, FloatBuffer.wrap(hole), longArrayOf(1,1,512,512)).use { mask ->
                graph.run(mapOf("img" to image, "hole_mask" to mask)).use { result ->
                    val data = (result[0] as OnnxTensor).floatBuffer
                    fun channel(i: Int) = (data.get(i).coerceIn(0f, 1f) * 255).toInt()
                    for (i in pixels.indices) if (hole[i] != 0f) {
                        pixels[i] = Color.rgb(channel(i), channel(PLANE+i), channel(2*PLANE+i))
                    }
                }
            }
        }
        return pixels
    }
}
