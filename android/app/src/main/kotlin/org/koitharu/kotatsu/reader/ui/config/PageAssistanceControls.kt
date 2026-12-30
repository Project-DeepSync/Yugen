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
internal fun PageAssistanceControls(
    toolbar: Boolean = false,
    request: Boolean? = null,
    consumed: () -> Unit = {},
    onStarted: () -> Unit,
) {
    val context = LocalContext.current
    val session = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
        .filterIsInstance<ReaderActivity>().firstOrNull()?.pageAssistance ?: return
    var dialog by remember { mutableStateOf("") }
    var pendingSource by remember { mutableStateOf(session.savedScript(true)) }
    var pending by remember { mutableStateOf<Pair<Boolean, () -> Unit>?>(null) }
    pending?.let { (japanese, start) ->
        ModelDownloadDialog(japanese, session.paddleModel(pendingSource), { pending = null }, { pending = null; start() })
    }
    val toggle: () -> Unit = {
        if (session.translating) session.clear()
        else if (session.configured(true) && session.advanced) {
            pending = (!session.localOnly && session.needsJapanese(session.savedScript(true), session.savedLayout(true))) to {
                session.startSaved(true); onStarted()
            }
        }
        else if (session.configured(true)) session.startSaved(true).also { onStarted() }
        else dialog = "Translate"
    }
    if (toolbar) {
        LaunchedEffect(request) {
            if (request != null) {
                pendingSource = session.savedScript(true)
                if (request) dialog = "Translate" else toggle()
                consumed()
            }
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QsActionCard(
                icon = R.drawable.ic_reader_translate,
                title = "Translate",
                subtitle = if (session.translating) "${session.detectedLanguage ?: "Detecting source"} → ${NovelTranslationLanguages.nameOf(session.language)} · On" else if (session.advanced) "Advanced · LemonMTL" else "Simple · Speech bubbles",
                modifier = Modifier.weight(1f),
                onConfigure = { dialog = "Translate" },
                onClick = toggle,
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
        session.failedSection?.let { reason ->
            QsActionRow(R.drawable.ic_reader_translate, "Retry failed sections", reason) {
                session.retryFailedSections()
                onStarted()
            }
        }
        if (session.translating) QsActionRow(R.drawable.ic_visibility, "Show original", session.status) { session.clear() }
        else session.status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
    if (dialog.isEmpty()) return
    if (dialog == "Translate") {
        ComicTranslationSheet(session, { dialog = "" }) { source, target, order, advanced, local ->
            val start = {
                session.run(source, target, true, order, advanced, refresh = true)
                dialog = ""
                onStarted()
            }
            pendingSource = source
            if (advanced) pending = (!local && session.needsJapanese(source, order)) to start
            else start()
        }
        return
    }
    var script by remember { mutableStateOf(session.savedScript(false)) }
    var language by remember { mutableStateOf(session.savedLanguage(false)) }
    ModalBottomSheet(
        onDismissRequest = { dialog = "" },
        shape = androidx.compose.foundation.shape.RoundedCornerShape(
            if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularReader) 2.dp else 28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Read aloud", style = MaterialTheme.typography.headlineSmall)
            org.koitharu.kotatsu.reader.ui.RecognitionPicker(false)
            LanguageChoice("Page language", script, listOf("auto" to "Detect automatically") + NovelTranslationLanguages.all) { script = it }
            LanguageChoice("Voice language", language, NovelTranslationLanguages.all) { language = it }
            var advance by org.koitharu.kotatsu.settings.compose.rememberBooleanPref(
                org.koitharu.kotatsu.core.prefs.AppSettings.KEY_COMIC_TTS_AUTO_ADVANCE, false)
            QsToggleRow(icon = R.drawable.ic_voice_over, title = "Auto-advance",
                subtitle = "Off follows your scrolling. On scrolls or turns pages after speech.",
                checked = advance, onCheckedChange = { advance = it })
            QsBannerCard(
                icon = R.drawable.ic_voice_over,
                title = "Read aloud",
                subtitle = "Use device speech engine",
                onClick = {
                    session.run(script, language, false, session.savedLayout(false))
                    dialog = ""
                    onStarted()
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
