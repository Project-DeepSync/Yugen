package org.koitharu.kotatsu.reader.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Main-thread reader visibility, independent of the ten-second progress autosave. */
internal class ReaderPresenceWindow(
    private val scope: CoroutineScope,
    private val onChange: (Boolean) -> Unit,
) {
    private var visible = false
    private var timeout: Job? = null

    fun start() {
        visible = true
        interact()
    }

    fun interact() {
        if (!visible) return
        if (timeout == null) onChange(true)
        timeout?.cancel()
        timeout = scope.launch {
            delay(5 * 60_000L)
            timeout = null
            onChange(false)
        }
    }

    fun stop() {
        visible = false
        timeout?.cancel()
        timeout = null
        onChange(false)
    }
}
