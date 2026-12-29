package org.koitharu.kotatsu.reader.ui

/** Local mask coordinates. Keep ink connected to the crop edge and large balloon contours. */
internal fun letterMask(pixels: IntArray, stride: Int, left: Int, top: Int, w: Int, h: Int): BooleanArray {
    val size = w * h
    val state = ByteArray(size)
    val queue = IntArray(size)
    val mask = BooleanArray(size)
    fun luminance(color: Int) = ((color shr 16 and 255) * 3 + (color shr 8 and 255) * 6 + (color and 255)) / 10
    val histogram = IntArray(256)
    for (y in 0 until h) for (x in 0 until w) histogram[luminance(pixels[(top+y)*stride+left+x])]++
    var count = 0
    val paper = histogram.indices.first { count += histogram[it]; count > size / 2 }
    for (y in 0 until h) for (x in 0 until w) {
        val value = luminance(pixels[(top+y)*stride+left+x])
        if (if (paper >= 128) value < paper - 44 else value > paper + 44) state[y*w+x] = 1
    }
    for (start in state.indices) {
        if (state[start].toInt() != 1) continue
        var head = 0
        var tail = 1
        queue[0] = start
        state[start] = 2
        var minX = w
        var maxX = 0
        var minY = h
        var maxY = 0
        while (head < tail) {
            val i = queue[head++]
            val x = i % w
            val y = i / w
            minX = minOf(minX,x)
            maxX = maxOf(maxX,x)
            minY = minOf(minY,y)
            maxY = maxOf(maxY,y)
            for (ny in maxOf(0,y-1)..minOf(h-1,y+1)) for (nx in maxOf(0,x-1)..minOf(w-1,x+1)) {
                val n = ny*w+nx
                if (state[n].toInt() == 1) {
                    state[n] = 2
                    queue[tail++] = n
                }
            }
        }
        val dx = maxX-minX+1
        val dy = maxY-minY+1
        val edge = minX == 0 || minY == 0 || maxX == w-1 || maxY == h-1
        val contour = dx >= w*.6f && dy >= h*.6f && tail < dx*dy*.24f
        if (!edge && !contour) for (j in 0 until tail) state[queue[j]] = 3
    }
    // Cover antialiasing around lettering without bleeding into protected strokes.
    for (i in state.indices) if (state[i].toInt() == 3) {
        for (dy in -1..1) for (dx in -1..1) {
            val n = i + dy*w + dx
            if (state[n].toInt() != 2) mask[n] = true
        }
    }
    return mask
}
