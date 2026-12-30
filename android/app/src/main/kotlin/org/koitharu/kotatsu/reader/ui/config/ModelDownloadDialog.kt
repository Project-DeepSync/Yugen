package org.koitharu.kotatsu.reader.ui.config

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.reader.ui.LemonInpaint
import org.koitharu.kotatsu.reader.ui.lemon.Model
import java.io.File

private val modelClient by lazy { OkHttpClient() }

@Composable
internal fun ModelDownloadDialog(japanese: Boolean, paddle: List<Model>?, cancel: () -> Unit, ready: () -> Unit) {
    val dir = LocalContext.current.noBackupFilesDir
    var missing by remember { mutableStateOf(emptyList<Model>()) }
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var current by remember { mutableIntStateOf(0) }
    var done by remember { mutableLongStateOf(0L) }
    val total = missing.sumOf { it.bytes }
    val running = attempt > 0 && !failed
    LaunchedEffect(attempt) {
        try {
            val models = withContext(Dispatchers.IO) {
                buildList {
                    add(Model.BUBBLE)
                    add(Model.REPAIR)
                    if (paddle != null) {
                        add(Model.PADDLE_DETECT)
                        addAll(paddle)
                    } else if (japanese) {
                        add(Model.TEXT)
                        add(Model.OCR)
                        add(Model.VOCAB)
                    }
                }.filterNot { LemonInpaint.valid(File(dir, it.filename), it) }
            }
            if (models.isEmpty()) { ready(); return@LaunchedEffect }
            current = 0
            missing = models
            done = models.sumOf { File(dir, it.filename + ".part").length().coerceAtMost(it.bytes) }
            if (attempt == 0) return@LaunchedEffect
            for ((index, model) in models.withIndex()) {
                current = index
                val base = models.take(index).sumOf { it.bytes } +
                    models.drop(index + 1).sumOf { File(dir, it.filename + ".part").length().coerceAtMost(it.bytes) }
                LemonInpaint.download(dir, modelClient, model) { done = base + it }
            }
            ready()
        } catch (e: java.io.IOException) { failed = true }
    }
    if (missing.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val fraction = done.toFloat() / total
    fun mb(size: Long) = "%.1f MB".format(size / 1e6)
    Dialog(onDismissRequest = cancel) {
        Surface(shape = RoundedCornerShape(28.dp), color = colors.surface) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = RoundedCornerShape(16.dp), color = colors.primaryContainer) {
                        Icon(painterResource(R.drawable.ic_download), null, Modifier.padding(12.dp).size(23.dp))
                    }
                    Column {
                        Text(if (paddle != null) "PaddleOCR + LemonMTL" else "LemonMTL", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                        Text(if (failed) "Download paused" else if (running) "Downloading…" else "Advanced translation",
                            style = MaterialTheme.typography.titleMedium)
                    }
                }
                Text(if (failed) "Check your connection and free space. Retry to continue from saved files."
                    else "Text detection, bubble recognition and cleanup run on your device. Translation still uses your chosen provider.",
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                Surface(shape = RoundedCornerShape(18.dp), color = colors.primary.copy(alpha = .08f)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(if (running) when (missing[current]) {
                                Model.PADDLE_DETECT, Model.TEXT -> "Text detection"
                                Model.BUBBLE -> "Speech bubbles"
                                Model.OCR -> "Japanese OCR"
                                Model.VOCAB -> "Vocabulary"
                                Model.REPAIR -> "Page cleanup"
                                Model.PADDLE_LATIN -> "Latin OCR"
                                Model.PADDLE_KOREAN -> "Korean OCR"
                                Model.PADDLE_CJK -> "Chinese / Japanese OCR"
                            } else "Model files", style = MaterialTheme.typography.labelLarge)
                            Text(if (running) "${(fraction * 100).toInt()}%" else mb(total - done),
                                color = colors.primary, style = MaterialTheme.typography.labelLarge)
                        }
                        if (attempt > 0) {
                            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                            Text("${mb(done)} of ${mb(total)}", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = cancel) { Text(if (running) "Pause" else "Cancel") }
                    if (!running) Button(onClick = { failed = false; attempt++ }) {
                        Text(if (failed) "Retry" else if (done > 0) "Resume" else "Download")
                    }
                }
            }
        }
    }
}
