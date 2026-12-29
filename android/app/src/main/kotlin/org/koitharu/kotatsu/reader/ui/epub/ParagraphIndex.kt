package org.koitharu.kotatsu.reader.ui.epub

/** Community block IDs count newlines in the complete chapter, including empty lines. */
internal class ParagraphIndex(private val text: CharSequence) {
    private val starts = buildList {
        add(0)
        for (i in text.indices) if (text[i] == '\n') add(i + 1)
    }

    fun block(offset: Int): Int {
        val position = starts.binarySearch(offset.coerceIn(0, text.length))
        return if (position >= 0) position else -position - 2
    }

    fun start(index: Int): Int {
        val end = end(index)
        if (end < 0) return -1
        var offset = starts[index]
        while (offset < end && text[offset].isWhitespace()) offset++
        return offset
    }

    fun end(index: Int): Int {
        val start = starts.getOrNull(index) ?: return -1
        var end = starts.getOrNull(index + 1)?.minus(1) ?: text.length
        while (end > start && text[end - 1].isWhitespace()) end--
        return if (end > start) end else -1
    }

    fun excerpt(index: Int): String {
        val end = end(index)
        return if (end < 0) "" else text.subSequence(starts[index], end).toString().trim()
    }
}
