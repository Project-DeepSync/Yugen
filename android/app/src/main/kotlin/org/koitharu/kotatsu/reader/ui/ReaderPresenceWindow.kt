package org.koitharu.kotatsu.reader.ui

/** Hands-free reading remains active until the reader leaves the screen. */
internal class ReaderPresenceWindow(private val onChange: (Boolean) -> Unit) {
    private var visible = false

    fun start() {
        if (visible) return
        visible = true
        onChange(true)
    }

    fun stop() {
        if (!visible) return
        visible = false
        onChange(false)
    }
}
