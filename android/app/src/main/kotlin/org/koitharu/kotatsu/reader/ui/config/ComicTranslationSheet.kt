package org.koitharu.kotatsu.reader.ui.config

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.koitharu.kotatsu.reader.ui.lemon.Model
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.*
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.reader.ui.*
import org.koitharu.kotatsu.reader.ui.epub.NovelTranslationLanguages
import org.koitharu.kotatsu.sync.backend.SecretStore

private suspend fun importFont(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
    val tmp = File.createTempFile("lettering", ".tmp", context.noBackupFilesDir)
    try {
        checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            tmp.outputStream().use { output ->
                val bytes = ByteArray(8192)
                var size = 0L
                while (true) {
                    ensureActive()
                    val count = input.read(bytes)
                    if (count < 0) break
                    size += count
                    require(size <= 24 * 1024 * 1024)
                    output.write(bytes, 0, count)
                }
            }
        }
        checkNotNull(Typeface.Builder(tmp).build())
        check(tmp.renameTo(File(context.noBackupFilesDir, "comic.font")))
    } finally { tmp.delete() }
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.onSurface.copy(alpha = .055f),
        RoundedCornerShape(23.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
private fun Choice(label: String, value: String, options: List<Pair<String, String>>, choose: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { expanded = true }.padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(options.find { it.first == value }?.second ?: value, Modifier.weight(1.35f), textAlign = TextAlign.End,
            style = MaterialTheme.typography.titleSmall, color = c.primary)
        Icon(painterResource(R.drawable.ic_expand_more), null, Modifier.size(18.dp))
    }
    if (expanded) {
        var query by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { expanded = false }, title = { Text(label) }, text = {
            Column {
                if (options.size > 20) TextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    shape = RoundedCornerShape(16.dp), placeholder = { Text("Search languages") })
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(options.filter { query.isBlank() || it.second.contains(query, true) || it.first.contains(query, true) }) { (id, name) ->
                        Row(Modifier.fillMaxWidth().clickable { expanded = false; choose(id) }.padding(vertical = 14.dp)) {
                            Text(name, Modifier.weight(1f), color = if (value == id) c.primary else c.onSurface)
                            if (value == id) Icon(painterResource(R.drawable.ic_ap_check), null, tint = c.primary)
                        }
                    }
                }
            }
        }, confirmButton = { TextButton({ expanded = false }) { Text("Close") } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComicTranslationSheet(session: PageAssistance, close: () -> Unit,
    start: (String, String, String, Boolean, Boolean) -> Unit) {
    val context = LocalContext.current.applicationContext
    val prefs = remember { context.getSharedPreferences("reader_languages", 0) }
    val store = remember { SecretStore(context) }
    val scope = rememberCoroutineScope()
    val c = MaterialTheme.colorScheme
    var advanced by remember { mutableStateOf(session.advanced) }
    var source by remember { mutableStateOf(session.savedScript(true)) }
    var target by remember { mutableStateOf(session.savedLanguage(true)) }
    var order by remember { mutableStateOf(session.savedLayout(true)) }
    var quality by remember { mutableStateOf(session.quality) }
    var local by remember { mutableStateOf(session.localOnly) }
    var paddle by remember { mutableStateOf(session.paddleEnabled) }
    var ink by remember { mutableIntStateOf(prefs.getInt("comic_ink", 0)) }
    var size by remember { mutableIntStateOf(prefs.getInt("comic_size", 100)) }
    var letterCase by remember { mutableStateOf(ComicCase.entries.find { it.name == prefs.getString("comic_case", null) } ?: ComicCase.ORIGINAL) }
    var blurPending by remember { mutableStateOf(!prefs.getBoolean("comic_show_pending", true)) }
    var font by remember { mutableStateOf(session.fontName) }
    var fontRevision by remember { mutableIntStateOf(0) }
    var engine by remember { mutableStateOf(session.selectedEngine ?: ComicEngine.GOOGLE) }
    var ready by remember { mutableStateOf(session.selectedEngine != null) }
    var region by remember { mutableStateOf(prefs.getString("azure_region", "").orEmpty()) }
    var key by remember(engine) { mutableStateOf("") }
    var saved by remember(engine) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        if (!ready && ReaderVision.load(context, true) != null) engine = ComicEngine.AI
        ready = true
    }
    LaunchedEffect(engine) {
        error = ""
        if (engine.keyed) saved = withContext(Dispatchers.IO) { !store.get(engine.secret).isNullOrBlank() }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                importFont(context, uri)
                fontRevision++
                font = "Custom"
                error = ""
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Choose a valid TTF or OTF file up to 24 MB." }
            finally { busy = false }
        }
    }
    val aiVision = engine == ComicEngine.AI && !advanced
    val auto = if (!aiVision && (advanced || local || engine.keyed)) "Automatic · manga or webtoon" else "Detect automatically"
    val hint = MaterialTheme.typography.bodySmall
    ModalBottomSheet(onDismissRequest = close, containerColor = c.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Translate manga", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                IconButton(close) { Icon(painterResource(R.drawable.ic_close), "Close") }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth().background(c.onSurface.copy(alpha = .06f), RoundedCornerShape(28.dp)).padding(4.dp)) {
                    listOf("Simple", "Advanced").forEachIndexed { i, label ->
                        val chosen = advanced == (i == 1)
                        Surface({ advanced = i == 1 }, Modifier.weight(1f), shape = RoundedCornerShape(24.dp),
                            color = if (chosen) c.primary else Color.Transparent) {
                            Text(label, Modifier.padding(vertical = 12.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
                Text(if (advanced) "LemonMTL finds bubbles and cleans the original lettering on device. Models download on first use."
                    else "Place translated text over the original lettering.", color = c.onSurfaceVariant, style = hint)
                Group {
                    Choice("Engine", engine.name, ComicEngine.entries.map { it.name to it.title }) { engine = ComicEngine.valueOf(it) }
                    if (engine.keyed) {
                        TextField(key, { key = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text(if (saved) "API key saved · enter to replace" else "API key") },
                            visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(16.dp))
                        if (engine == ComicEngine.MICROSOFT) TextField(region, { region = it.trim() }, Modifier.fillMaxWidth(),
                            singleLine = true, label = { Text("Azure region · if required") }, shape = RoundedCornerShape(16.dp))
                        if (saved) TextButton({
                            val selected = engine
                            scope.launch {
                                withContext(Dispatchers.IO) { store.set(selected.secret, null) }
                                if (engine == selected) { saved = false; key = "" }
                            }
                        }) { Text("Forget saved key") }
                        Text("Only recognized text goes to ${engine.title}. Your provider may charge for use.", style = hint, color = c.onSurfaceVariant)
                        if (engine == ComicEngine.CAIYUN) Text("Choose Chinese as the source or destination.", style = hint)
                    } else if (engine == ComicEngine.AI) RecognitionPicker(true, advanced = advanced, aiOnly = true)
                    else Text(if (advanced || local) "Google receives recognized text only." else "Automatic OCR may send page images to Google Lens.",
                        style = hint, color = c.onSurfaceVariant)
                    HorizontalDivider(color = c.onSurface.copy(alpha = .09f))
                    Choice("Page language", source, listOf("auto" to auto) + NovelTranslationLanguages.all) { source = it }
                    Choice("Translate into", target, NovelTranslationLanguages.all) { target = it }
                    Choice("Reading order", order, listOf("auto" to "Automatic", "rtl" to "Right to left", "ltr" to "Left to right", "webtoon" to "Webtoon")) { order = it }
                }
                if (!aiVision) Group {
                    if (advanced || !engine.keyed) Choice("OCR", when {
                        advanced && paddle -> "paddle"
                        local -> "ml"
                        else -> "auto"
                    }, buildList {
                        add("auto" to if (advanced) "LemonMTL + ML Kit" else "Automatic")
                        add("ml" to "ML Kit · on device")
                        if (advanced) add("paddle" to "PaddleOCR · PP-OCRv5")
                    }) { paddle = it == "paddle"; local = it == "ml" }
                    else Text("On-device OCR · ML Kit", style = MaterialTheme.typography.titleSmall)
                    if (advanced && paddle) {
                        val model = Model.paddleModels(source)
                        Text(if (model == null) "Choose a page language above, such as Spanish, Korean or Chinese."
                            else if (source == "auto") "Automatically selects Latin, Korean or Chinese/Japanese OCR · %.1f MB. Choose a language for a smaller download.".format((model.sumOf { it.bytes } + Model.PADDLE_DETECT.bytes) / 1e6)
                            else "On-device text detection and recognition · %.1f MB for both models.".format((model.first().bytes + Model.PADDLE_DETECT.bytes) / 1e6),
                            style = hint, color = c.onSurfaceVariant)
                    } else if (advanced && !local) Text("CharSpot reads Japanese. ML Kit reads other scripts.", style = hint, color = c.onSurfaceVariant)
                    Row {
                        Text("Reading pictures", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text(quality.label, color = c.primary, style = MaterialTheme.typography.titleMedium)
                    }
                    Slider(quality.ordinal.toFloat(), { quality = ScanQuality.entries[it.roundToInt()] }, steps = 1, valueRange = 0f..2f)
                    Row {
                        Text("Fast", Modifier.weight(1f), style = hint)
                        Text("Quality", style = hint)
                    }
                    Text(if (advanced && paddle) "Higher quality scans at a larger resolution to find smaller lettering." else quality.hint, color = c.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
                Group {
                    val fonts = remember(fontRevision) {
                        listOf("Bold", "Sans", "Serif", "Monospace") +
                            if (File(context.noBackupFilesDir, "comic.font").exists()) listOf("Custom") else emptyList()
                    }
                    Choice("Lettering font", font, fonts.map { it to it }) { font = it }
                    val face = remember(font, fontRevision) { FontFamily(comicTypeface(context, font)) }
                    Choice("Lettering colour", ink.toString(), listOf(
                        0 to "Automatic contrast", Color.Black.toArgb() to "Black", Color.White.toArgb() to "White",
                        0xFF20469A.toInt() to "Blue", 0xFFB62C3A.toInt() to "Red", 0xFF157553.toInt() to "Green"
                    ).map { it.first.toString() to it.second }) { ink = it.toInt() }
                    Row {
                        Text("Lettering size", Modifier.weight(1f))
                        Text("$size%", color = c.primary)
                    }
                    Slider(size.toFloat(), { size = (it/10).roundToInt()*10 }, steps = 7, valueRange = 70f..150f)
                    Text("100% fits the bubble. Larger sizes use spare space where available.", style = hint, color = c.onSurfaceVariant)
                    Text("Letter case", style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth().background(c.onSurface.copy(alpha = .06f), RoundedCornerShape(20.dp)).padding(4.dp)) {
                        ComicCase.entries.forEach { option ->
                            val selected = letterCase == option
                            Surface(onClick = { letterCase = option }, modifier = Modifier.weight(if (option == ComicCase.ORIGINAL) 1.4f else 1f),
                                color = if (selected) c.primary else Color.Transparent, shape = RoundedCornerShape(16.dp)) {
                                Text(option.label, Modifier.padding(vertical = 12.dp), textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelMedium, color = if (selected) c.onPrimary else c.onSurface)
                            }
                        }
                    }
                    Text(letterCase.format("The next chapter begins.", false, java.util.Locale.forLanguageTag(target)),
                        Modifier.fillMaxWidth().background(if (ink == Color.White.toArgb()) Color.Black else Color.White, RoundedCornerShape(16.dp)).padding(14.dp),
                        fontFamily = face, color = if (ink == 0) Color.Black else Color(ink),
                        fontSize = MaterialTheme.typography.titleMedium.fontSize * (size/100f), textAlign = TextAlign.Center)
                    TextButton({ picker.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-opentype", "application/octet-stream")) },
                        enabled = !busy) { Text("Import TTF or OTF") }
                }
                Group {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Blur while translating", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Switch(blurPending, { blurPending = it })
                    }
                    Text(if (blurPending) "Each section comes into focus when it’s ready." else "Keep the original page clear while you wait.",
                        style = hint, color = c.onSurfaceVariant)
                }
            }
            if (error.isNotBlank()) Text(error, color = c.error, style = hint)
            Button({
                val chosen = engine
                val secret = key
                busy = true
                scope.launch {
                    try {
                        if (advanced && paddle && Model.paddleModels(source) == null) {
                            error = "Select a supported page language for PaddleOCR."
                            return@launch
                        }
                        if (chosen == ComicEngine.AI && ReaderVision.load(context, true) == null) {
                            error = "Set up and choose an AI model first."
                            return@launch
                        }
                        if (chosen == ComicEngine.CAIYUN && source != "auto" && !source.startsWith("zh") && !target.startsWith("zh")) {
                            error = "Caiyun needs Chinese on one side of the translation."
                            return@launch
                        }
                        if (chosen.keyed && secret.isNotBlank()) withContext(Dispatchers.IO) { store.set(chosen.secret, secret) }
                        prefs.edit().putString("comic_engine", chosen.name).putString("azure_region", region)
                            .putInt("comic_size", size).putInt("comic_ink", ink).putString("comic_case", letterCase.name)
                            .putBoolean("comic_show_pending", !blurPending).putBoolean("comic_paddle", paddle)
                            .putString("comic_scan", quality.name).putString("comic_font", font).putBoolean("comic_ml", local).apply()
                        start(source, target, order, advanced, local)
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = "Couldn’t save translation settings." }
                    finally { busy = false }
                }
            }, enabled = ready && !busy && (!engine.keyed || saved || key.isNotBlank()),
                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).height(52.dp)) { Text(if (session.translating) "Translate again" else "Start translating") }
            if (session.translating) TextButton({ session.clear(); close() }, Modifier.fillMaxWidth()) { Text("Show original") }
        }
    }
}
