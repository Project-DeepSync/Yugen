package org.koitharu.kotatsu.reader.ui.config

import android.content.ContextWrapper
import org.koitharu.kotatsu.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.reader.ui.ReaderActivity
import org.koitharu.kotatsu.reader.ui.epub.NovelTranslationLanguages

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageAssistanceControls(onStarted: () -> Unit) {
    val context = LocalContext.current
    val session = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
        .filterIsInstance<ReaderActivity>().firstOrNull()?.pageAssistance ?: return
    var dialog by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pair<Boolean, () -> Unit>?>(null) }
    pending?.let { (japanese, start) ->
        ModelDownloadDialog(japanese, { pending = null }, { pending = null; start() })
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QsActionCard(
            icon = R.drawable.ic_language,
            title = "Translate",
            subtitle = if (session.translating) "${session.detectedLanguage ?: "Detecting source"} → ${NovelTranslationLanguages.nameOf(session.language)} · On" else if (session.advanced) "Advanced · LemonMTL" else "Simple · Speech bubbles",
            modifier = Modifier.weight(1f),
            onConfigure = { dialog = "Translate" },
            onClick = {
                if (session.translating) session.clear()
                else if (session.configured(true) && session.advanced) {
                    pending = session.needsJapanese(session.savedScript(true), session.savedLayout(true)) to {
                        session.startSaved(true); onStarted()
                    }
                }
                else if (session.configured(true)) session.startSaved(true).also { onStarted() }
                else dialog = "Translate"
            },
        )
        QsActionCard(
            icon = R.drawable.ic_voice_over,
            title = "TTS",
            subtitle = if (session.active && !session.translating) "Stop reading" else "Read aloud",
            modifier = Modifier.weight(1f),
            onConfigure = { dialog = "TTS" },
            onClick = {
                if (session.active && !session.translating) session.clear()
                else if (session.configured(false)) session.startSaved(false).also { onStarted() }
                else dialog = "TTS"
            },
        )
    }
    if (session.translating) QsActionRow(R.drawable.ic_visibility, "Show original", session.status) { session.clear() }
    else session.status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    if (dialog.isEmpty()) return
    val translate = dialog == "Translate"
    var script by remember { mutableStateOf(session.savedScript(translate)) }
    var language by remember { mutableStateOf(session.savedLanguage(translate)) }
    var advanced by remember { mutableStateOf(session.advanced) }
    var readingLayout by remember { mutableStateOf(session.savedLayout(translate)) }
    ModalBottomSheet(
        onDismissRequest = { dialog = "" },
        shape = androidx.compose.foundation.shape.RoundedCornerShape(
            if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularReader) 2.dp else 28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (translate) "Translate as you read" else "Read aloud", style = MaterialTheme.typography.headlineSmall)
            if (translate) {
                val colors = MaterialTheme.colorScheme
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Simple", "Advanced").forEachIndexed { index, name ->
                        val chosen = advanced == (index == 1)
                        Surface(onClick = { advanced = index == 1 }, modifier = Modifier.weight(1f),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                            color = if (chosen) colors.primary else colors.surfaceContainerHigh) {
                            Text(name, Modifier.padding(vertical = 13.dp), style = MaterialTheme.typography.titleSmall,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
                Text(if (advanced) "LemonMTL · On-device text and bubble detection, OCR and cleanup. Up to 38 MB on first use. Auto assumes Japanese manga or Korean webtoons. Choose the page language for other scripts."
                    else "Quick translation with text overlays.",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            org.koitharu.kotatsu.reader.ui.RecognitionPicker(translate, advanced = translate && advanced)
            if (translate) {
                LanguageChoice("Page language", script, listOf("auto" to if (advanced) "Japanese manga / Korean webtoon" else "Detect automatically (all languages)") + NovelTranslationLanguages.all) { script = it }
                LanguageChoice("Translate into", language, NovelTranslationLanguages.all) { language = it }
                LanguageChoice("Comic reading order", readingLayout, listOf(
                    "auto" to "Detect automatically",
                    "rtl" to "Manga page · right to left",
                    "ltr" to "Page · left to right",
                    "webtoon" to "Webtoon · top to bottom",
                )) { readingLayout = it }
            } else {
                LanguageChoice("Page language", script, listOf("auto" to "Detect automatically") + NovelTranslationLanguages.all) { script = it }
                LanguageChoice("Voice language", language, NovelTranslationLanguages.all) { language = it }
                var advance by org.koitharu.kotatsu.settings.compose.rememberBooleanPref(
                    org.koitharu.kotatsu.core.prefs.AppSettings.KEY_COMIC_TTS_AUTO_ADVANCE, false)
                QsToggleRow(icon = R.drawable.ic_voice_over, title = "Auto-advance",
                    subtitle = "Off follows your scrolling. On scrolls or turns pages after speech.",
                    checked = advance, onCheckedChange = { advance = it })
            }
            QsBannerCard(
                icon = if (translate) R.drawable.ic_language else R.drawable.ic_voice_over,
                title = if (translate) "Start translating" else "Read aloud",
                subtitle = if (translate) "Use the selected recognition settings" else "Use device speech engine",
                onClick = {
                    val start = {
                        session.run(script, language, translate, readingLayout, advanced)
                        dialog = ""
                        onStarted()
                    }
                    if (translate && advanced) pending = session.needsJapanese(script, readingLayout) to start
                    else start()
                },
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun LanguageChoice(label: String, value: String, options: List<Pair<String,String>>, choose: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    Box {
        QsActionRow(R.drawable.ic_ap_language, label, options.first { it.first == value }.second) { open = true }
        DropdownMenu(open, { open = false; query = "" }, Modifier.heightIn(max = 360.dp)) {
            Column(Modifier.width(280.dp).heightIn(max = 340.dp)) {
                if (options.size > 24) {
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        placeholder = { Text("Search languages") }, singleLine = true)
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    options.filter { query.isBlank() || it.second.contains(query, ignoreCase = true) || it.first.contains(query, ignoreCase = true) }
                        .forEach { (code, name) ->
                            DropdownMenuItem(text = { Text(name) }, onClick = { choose(code); open = false; query = "" })
                        }
                }
            }
        }
    }
}
