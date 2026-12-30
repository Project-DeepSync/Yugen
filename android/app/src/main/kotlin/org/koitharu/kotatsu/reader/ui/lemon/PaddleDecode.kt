package org.koitharu.kotatsu.reader.ui.lemon

import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min

internal fun decodePaddle(scores: FloatBuffer, alphabet: List<String>): String =
    paddleResult(scores, alphabet).first

internal fun paddleResult(scores: FloatBuffer, alphabet: List<String>): Pair<String, Float> {
    require(scores.remaining() % alphabet.size == 0)
    val result = StringBuilder()
    var previous = -1
    var confidence = 0f
    var count = 0
    while (scores.hasRemaining()) {
        var best = 0
        var value = scores.get()
        for (index in 1 until alphabet.size) {
            val score = scores.get()
            if (score > value) { best = index; value = score }
        }
        if (best != 0 && best != previous) {
            result.append(alphabet[best])
            confidence += value
            count++
        }
        previous = best
    }
    val score = if (count > 0) confidence / count else 0f
    val text = result.toString().trim()
    return if (score < .48f || text.isEmpty()) "" to 0f else text to score
}

internal fun paddleLines(scores: FloatBuffer, w: Int, h: Int): List<Box> {
    require(scores.remaining() == w*h)
    val queue = IntArray(w*h)
    val regions = mutableListOf<Box>()
    for (seed in queue.indices) {
        if (scores.get(seed) < .30f) continue
        var total = scores.get(seed)
        scores.put(seed,0f)
        var head = 0
        var tail = 1
        queue[0] = seed
        var left = w
        var right = 0
        var top = h
        var bottom = 0
        while (head < tail) {
            val pos = queue[head++]
            val x = pos%w
            val y = pos/w
            left = min(x,left)
            right = max(x+1,right)
            top = min(y,top)
            bottom = max(y+1,bottom)
            for (ny in max(0,y-1)..min(h-1,y+1)) for (nx in max(0,x-1)..min(w-1,x+1)) {
                val n = ny*w+nx
                val score = scores.get(n)
                if (score < .30f) continue
                total += score
                scores.put(n,0f)
                queue[tail++] = n
            }
        }
        val dx = right-left
        val dy = bottom-top
        if (min(dx,dy)<3 || tail<12 || total/tail < .55f) continue
        val pad = .75f*dx*dy/(dx+dy)
        regions += Box(max(0f,left-pad),max(0f,top-pad),min(w.toFloat(),right+pad),min(h.toFloat(),bottom+pad))
        if (regions.size == 256) break
    }
    return regions.sortedWith(compareBy({ it.top }, { it.left }))
}
