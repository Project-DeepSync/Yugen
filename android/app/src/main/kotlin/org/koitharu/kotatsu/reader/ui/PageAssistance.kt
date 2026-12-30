package org.koitharu.kotatsu.reader.ui

import android.graphics.*
import android.animation.ValueAnimator
import androidx.core.animation.doOnEnd
import org.koitharu.kotatsu.reader.ui.lemon.LemonReader
import android.graphics.drawable.Drawable
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.flow.first
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.koitharu.kotatsu.core.prefs.ReaderMode
import java.util.Locale
import org.koitharu.kotatsu.core.util.ext.isZipUri
import java.util.WeakHashMap
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withPermit
import org.koitharu.kotatsu.parsers.util.await
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject

internal class PageAssistance(private val activity: ReaderActivity) {
    companion object {
        private val pages = WeakHashMap<SubsamplingScaleImageView, Long>()
        private val client by lazy { OkHttpClient() }
        private val images = WeakHashMap<SubsamplingScaleImageView, Source>()
        fun ready(view: SubsamplingScaleImageView, uri: android.net.Uri?, crop: Rect?) {
            if (uri != null) images[view] = Source(uri, crop?.let { Rect(it) })
        }
        fun bind(view: SubsamplingScaleImageView, id: Long?) {
            if (id != pages[view]) images.remove(view)
            if (id == null) pages.remove(view) else pages[view] = id
        }
    }

    private data class Source(val uri: android.net.Uri, val crop: Rect?)
    private data class Band(val id: Long, val row: Int, val width: Int, val height: Int)
    private data class Bubble(val area: RectF, val text: String, val paper: Int, val clean: Bitmap? = null, val caps: Boolean = false)
    private val prefs = activity.getSharedPreferences("reader_languages", 0)
    var active by mutableStateOf(false)
    var translating by mutableStateOf(false)
    var status by mutableStateOf<String?>(null)
    var detectedLanguage by mutableStateOf<String?>(null)
    var script = prefs.getString("script", "auto") ?: "auto"
    var language = prefs.getString("language", "en") ?: "en"
    var readingLayout = prefs.getString("layout", "auto") ?: "auto"
    private var job: Job? = null
    private var listening = false
    private val layers = mutableListOf<Pair<SubsamplingScaleImageView, Drawable>>()

    var failedSection by mutableStateOf<String?>(null)
        private set
    private var retryWork: (() -> Unit)? = null
    fun retryFailedSections() { retryWork?.invoke() }

    private var pauseWork: (() -> Unit)? = null

    fun pause() {
        if (translating) pauseWork?.invoke() else clear()
    }

    private suspend fun awaitForeground() {
        activity.lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
    }

    fun clear() {
        retryWork = null
        failedSection = null
        pauseWork = null
        job?.cancel()
        job = null
        if (listening) activity.closePageSpeech()
        listening = false
        layers.forEach { (v, d) -> v.overlay.remove(d) }
        layers.clear()
        status = null
        detectedLanguage = null
        active = false
        translating = false
    }

    private val promotion = Regex(
        """(?i)\b(?:https?://|www\.|discord\s*\.\s*gg|[\w-]+\.(?:com|net|org|xyz|io|gg|me|to)\b|(?:join|visit) (?:our |us on )?discord|follow us on|support us on|download (?:our|the) app|read (?:more|ahead|early chapters|the latest chapters) (?:on|at)|scan (?:the |this )?qr code|paid advertisement|sponsored by)"""
    )
    var advanced by mutableStateOf(prefs.getBoolean("lemon_advanced", false))
        private set

    fun configured(t: Boolean) = prefs.contains("script_$t")
    fun savedScript(t: Boolean) = prefs.getString("script_$t", prefs.getString("script","auto")) ?: "auto"
    fun savedLanguage(t: Boolean) = prefs.getString("language_$t", prefs.getString("language","en")) ?: "en"
    fun savedLayout(t: Boolean) = prefs.getString("layout_$t", prefs.getString("layout","auto")) ?: "auto"
    val selectedEngine get() = ComicEngine.entries.find { it.name == prefs.getString("comic_engine", null) }
    val quality get() = ScanQuality.entries.find { it.name == prefs.getString("comic_scan", null) } ?: ScanQuality.BALANCED
    val paddleEnabled get() = prefs.getBoolean("comic_paddle", false)
    fun paddleModel(source: String) = if (paddleEnabled) org.koitharu.kotatsu.reader.ui.lemon.Model.paddleModels(source) else null
    val localOnly get() = prefs.getBoolean("comic_ml", false)
    val fontName get() = prefs.getString("comic_font", "Bold") ?: "Bold"

    fun needsJapanese(source: String, layout: String) =
        source == "ja" || source == "auto" && !activity.speechWebtoon && layout != "webtoon"

    fun startSaved(t: Boolean) = run(savedScript(t), savedLanguage(t), t, savedLayout(t))

    fun run(source: String, target: String, translate: Boolean, layout: String = readingLayout, useAdvanced: Boolean = advanced, refresh: Boolean = false) {
        clear()
        script = source
        language = target
        readingLayout = layout
        prefs.edit().putString("script_$translate", source).putString("language_$translate", target).putString("layout_$translate", layout).apply()
        if (translate) {
            advanced = useAdvanced
            prefs.edit().putBoolean("lemon_advanced", advanced).apply()
        }
        val lemon = translate && useAdvanced
        val paddle = if (lemon) paddleModel(source) else null
        val engine = if (translate) selectedEngine else null
        val mlOnly = translate && localOnly
        val scanQuality = if (translate) quality else ScanQuality.FAST
        translating = translate
        active = true
        status = "Reading text…"
        job = activity.lifecycleScope.launch {
            if (translate) awaitForeground()
            var cleanup: LemonInpaint? = null
            var localPipeline: LemonReader? = null
            try {
                val provider = if (engine == null || engine == ComicEngine.AI) ReaderVision.load(activity, translate) else null
                if (engine == ComicEngine.AI && provider == null) throw VisionFailure("Choose a model in Translate settings")
                val translator = engine?.let { ComicTranslator.load(activity, it) }
                val letterCase = ComicCase.entries.find { it.name == prefs.getString("comic_case", null) } ?: ComicCase.ORIGINAL
                val letterScale = prefs.getInt("comic_size", 100).coerceIn(70, 150) / 100f
                val ink = prefs.getInt("comic_ink", 0)
                val blurPending = translate && !prefs.getBoolean("comic_show_pending", true)
                val lettering = withContext(Dispatchers.IO) { comicTypeface(activity, fontName) }
                val vision = if (lemon) null else provider
                val inpaint = if (lemon) {
                    status = "Preparing LemonMTL cleanup…"
                    try { LemonInpaint.prepare(activity.noBackupFilesDir, client) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) {
                        clear()
                        android.widget.Toast.makeText(activity, "Cleanup model unavailable. Check connection or use Simple.", android.widget.Toast.LENGTH_LONG).show()
                        return@launch
                    }
                } else null
                cleanup = inpaint
                val japanese = needsJapanese(source, layout)
                val detector = if (lemon) try {
                    LemonReader.prepare(activity.noBackupFilesDir, client, japanese && !mlOnly && paddle == null, paddle) { status = it }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    clear()
                    android.widget.Toast.makeText(activity, "LemonMTL model download failed. Check connection or use Simple.", android.widget.Toast.LENGTH_LONG).show()
                    return@launch
                } else null
                localPipeline = detector
                var speechFallback: String? = null
                val visionSlot = kotlinx.coroutines.sync.Semaphore(1)
                fun switchToLocal(reason: String) {
                    if (speechFallback != null) return
                    speechFallback = reason
                    android.widget.Toast.makeText(activity, "$reason. Reading on device.", android.widget.Toast.LENGTH_LONG).show()
                }
                val localOcr = source != "auto" && source.substringBefore('-') in setOf("en", "es", "fr", "de", "it", "pt", "nl", "tr", "id", "ms", "vi", "pl", "ro", "sv", "cs", "da", "fi", "no", "hu", "hr", "sk", "sl", "et", "lv", "lt", "mt", "is", "sq", "sw", "uz", "az", "ca", "eu", "gl", "af", "zu", "cy", "ga", "mi", "sq", "ja", "zh", "ko", "hi")
                val reader = if (localOcr && paddle == null) recognizer(source.substringBefore('-')) else null
                val extraReader = when {
                    paddle != null && scanQuality == ScanQuality.CAREFUL && (source == "ko" || source == "auto" && activity.speechWebtoon) -> recognizer("ko")
                    paddle != null -> null
                    (lemon || mlOnly || translator != null) && !localOcr -> recognizer(if (japanese) "ja" else if (source == "auto") "ko" else source)
                    localOcr -> null
                    !translate -> recognizer((if (source == "auto") target else source).substringBefore('-'))
                    source != "auto" -> null
                    translate -> recognizer(if (japanese) "ja" else "ko")
                    else -> null
                }
                val latinReader = if (translate && source == "auto" && extraReader != null) recognizer("es") else null
                var spanishContext = false
                val webScroll = activity.speechWebtoon
                val aheadLimit = if (lemon && webScroll && !japanese && provider == null && translator == null) 2 else 1
                val cache = android.util.LruCache<Band, List<Bubble>>(if (lemon) 4 + aheadLimit else 24)
                val attached = mutableMapOf<Band, Pair<SubsamplingScaleImageView, Drawable>>()
                var read = emptySet<Triple<Long,Int,Int>>()
                var batch = 0
                var wasPaused = false
                // Allow one webtoon section to be read while another waits for Google or repair.
                // Bound both memory and concurrent network work across the entire session.
                val pipelined = (aheadLimit == 2 || (lemon && provider != null)) && Runtime.getRuntime().maxMemory() >= 256L * 1024 * 1024
                val parallel = kotlinx.coroutines.sync.Semaphore(if (pipelined) 2 else if (lemon) 1 else 3)
                val scanSlot = kotlinx.coroutines.sync.Semaphore(1)
                val requests = kotlinx.coroutines.sync.Semaphore(2)
                fun attachTranslation(view: SubsamplingScaleImageView, band: Band, bubbles: List<Bubble>) {
                    if (pages[view] != band.id || !view.isShown) return
                    val layer = Letters(view, band.id, bubbles, lettering, letterCase, letterScale, ink, Locale.forLanguageTag(target))
                    layer.setBounds(0, 0, view.width, view.height)
                    attached.remove(band)?.let { (old, d) -> old.overlay.remove(d); layers.remove(old to d) }
                    view.overlay.add(layer)
                    attached[band] = view to layer
                    layers.add(view to layer)
                }
                val running = mutableMapOf<Band, Job>()
                if (translate) pauseWork = {
                    running.values.toList().forEach { it.cancel() }
                    running.clear()
                }
                val lookAhead = kotlinx.coroutines.sync.Semaphore(1)
                val retryAfter = mutableMapOf<Band, Long>()
                val failures = mutableMapOf<Band, String>()
                if (translate) retryWork = {
                    for (key in failures.keys) retryAfter.remove(key)
                    failures.clear()
                    failedSection = null
                    status = "Retrying translation…"
                }
                suspend fun settled() {
                    do {
                        val position = activity.speechPosition()
                        delay(145)
                    } while (!activity.speechReady() || position == null || position != activity.speechPosition())
                }
                try {
                    do {
                        if (translate) awaitForeground() else settled()
                        val words = mutableListOf<String>()
                        val lineOffsets = mutableMapOf<Triple<Long, Int, Int>, Int>()
                        val current = mutableSetOf<Triple<Long,Int,Int>>()
                        val before = activity.speechPosition()
                        var failed = false
                        val screenHeight = activity.window.decorView.height
                        val visible = pages.toList().filter { (v, _) ->
                            if (!v.isReady || !v.isShown || v.rootView != activity.window.decorView) return@filter false
                            if (v.getLocalVisibleRect(Rect())) return@filter true
                            if (!webScroll) return@filter false
                            val xy = IntArray(2)
                            v.getLocationInWindow(xy)
                            xy[1] in screenHeight until screenHeight * 2
                        }.sortedBy { (v, _) -> IntArray(2).also { v.getLocationInWindow(it) }[1] }
                        val seen = mutableSetOf<Band>()
                        val speechJobs = mutableListOf<Job>()
                        val lines = mutableListOf<Triple<Band, Float, Float>>()
                        val preload = mutableListOf<() -> Unit>()
                        var advancedAhead = 0
                        for ((v, id) in visible) {
                            val area = Rect()
                            val offscreen = !v.getLocalVisibleRect(area)
                            if (offscreen) area.set(0, 0, v.width, minOf(screenHeight, v.height))
                            if (area.height() < 12 || pages[v] != id) continue
                            val start = v.viewToSourceCoord(area.left.toFloat(), area.top.toFloat()) ?: continue
                            val end = v.viewToSourceCoord(area.right.toFloat(), area.bottom.toFloat()) ?: continue
                            val width = v.sWidth
                            val height = v.sHeight
                            if (width < 1 || height < 1) continue
                            val step = 1800
                            val lastVisible = minOf(height - 1, end.y.toInt()) / step
                            val last = if (webScroll && !offscreen) minOf((height - 1) / step, lastVisible + aheadLimit) else lastVisible
                            for (row in start.y.toInt().coerceAtLeast(0)/step..last) {
                                val ahead = offscreen || row > lastVisible
                                val band = Band(id, row, width, height)
                                if (ahead && lemon) {
                                    // Share the same look-ahead budget across image boundaries.
                                    if (provider != null || translator != null || advancedAhead >= aheadLimit) continue
                                    advancedAhead++
                                } else if (ahead && (translator != null || preload.size >= 3)) continue
                                seen.add(band)
                                if (attached[band]?.first === v) continue
                                // Restoring a recycled view needs no OCR or translator permit.
                                if (translate) {
                                    val cached = cache.get(band)
                                    if (cached != null) {
                                        attachTranslation(v, band, cached)
                                        continue
                                    }
                                }
                                if (!translate && !ahead) {
                                    val xy = IntArray(2)
                                    v.getLocationInWindow(xy)
                                    val cutoff = if (webScroll && activity.settings.isComicTtsAutoAdvance && activity.canScrollSpeech())
                                        v.viewToSourceCoord(0f, screenHeight * .72f - xy[1])?.y ?: end.y else end.y
                                    lines += Triple(band, start.y, minOf(end.y, cutoff))
                                }
                                if (!translate && cache.get(band) != null) continue
                                val top = row * step
                                val slice = Rect(0, maxOf(0, top - 180), width, minOf(height, top + step + 180))
                                suspend fun processBand() {
                                    if (pages[v] != id || !v.isShown) return
                                    var cover: PendingPage? = null
                                    var phase = "Could not open this page"
                                    try {
                                        var bubbles = cache.get(band) ?: if (translate && !refresh && !lemon && vision == null) loadPageBand(v, band, source, target) else null
                                        if (bubbles == null) {
                                            if (!ahead) status = "Reading text…"
                                            // A recycled reader view can report dimensions before
                                            // the page loader binds its new source. No API call yet.
                                            if (images[v] == null && translate) {
                                                retryAfter[band] = android.os.SystemClock.elapsedRealtime() + 350
                                                if (!ahead) status = "Waiting for page…"
                                                return
                                            }
                                            val image = render(v, slice)
                                            if (pages[v] != id) { image.recycle(); return }
                                            val sx = width.toFloat() / image.width
                                            val sy = slice.height().toFloat() / image.height
                                            try {
                                                if (blurPending) {
                                                    val preview = withContext(Dispatchers.Default) {
                                                        PendingPage.preview(image)
                                                    }
                                                    if (pages[v] != id || !v.isShown) return
                                                    val pending = PendingPage(v, id, slice, top, minOf(top + step, height), preview)
                                                    pending.setBounds(0, 0, v.width, v.height)
                                                    v.overlay.add(pending)
                                                    layers.add(v to pending)
                                                    cover = pending
                                                }
                                                phase = if (paddle != null) "PaddleOCR could not read this section" else "Text recognition failed"
                                                val blocks = run {
                                                    suspend fun onDevice(): List<Bubble> =
                                                        recognizePanel(image, reader ?: extraReader, null, true, sx, sy, slice, top, step)
                                                    suspend fun fromModel(): List<Bubble> =
                                                        checkNotNull(vision).read(image, source, if (translate) target else null, if (webScroll) "webtoon" else readingLayout)
                                                            .mapNotNull { (rect, text) ->
                                                                val cy = slice.top + rect.centerY() * sy
                                                                if (cy < top || cy >= top + step) return@mapNotNull null
                                                                Bubble(RectF(rect.left*sx, slice.top + rect.top*sy, rect.right*sx, slice.top + rect.bottom*sy),
                                                                    text, if (!translate) 0 else surround(image, Rect(rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt())))
                                                            }
                                                    when {
                                                        vision == null && !translate -> onDevice()
                                                        vision == null -> {
                                                            suspend fun scan() = recognizePanel(image, reader, extraReader, false, sx, sy, slice, top, step, detector, scanQuality, mlOnly || translator != null, latinReader)
                                                            if (pipelined) scanSlot.withPermit { scan() } else scan()
                                                        }
                                                        translate -> fromModel()
                                                        else -> {
                                                            val result = visionSlot.withPermit {
                                                                if (speechFallback != null) null else try {
                                                                    withTimeoutOrNull(4500L) { fromModel() }
                                                                        ?: throw VisionFailure("AI timed out")
                                                                } catch (e: CancellationException) { throw e }
                                                                catch (e: Exception) {
                                                                    switchToLocal(visionFailureReason(e))
                                                                    null
                                                                }
                                                            }
                                                            if (result.isNullOrEmpty()) onDevice() else result
                                                        }
                                                    }
                                                }
                                                // Lens can report each vertical Japanese/Chinese line as a separate
                                                // paragraph. Join adjacent columns into one speech balloon in the
                                                // traditional right-to-left order before translating it.
                                                val webtoon = readingLayout == "webtoon" || readingLayout == "auto" &&
                                                    (activity.readerMode == ReaderMode.WEBTOON ||
                                                        activity.readerMode == null && height.toFloat() / width.toFloat() >= 2.2f)
                                                val detected = blocks.filterNot { promotion.containsMatchIn(it.text) }
                                                val cjkPage = detected.any { item -> item.text.any(::isJapaneseCharacter) }
                                                val alreadyGrouped = lemon
                                                val grouped = if (cjkPage && !alreadyGrouped) mergeVerticalColumns(detected) else detected
                                                val verticalCjk = detected.any { item ->
                                                    item.text.any(::isJapaneseCharacter) && item.area.height() >= item.area.width() * 1.15f
                                                }
                                                val japaneseDirection = when (readingLayout) {
                                                    "rtl" -> true
                                                    "ltr", "webtoon" -> false
                                                    else -> source == "ja" || detected.any { item -> item.text.any { it in '\u3040'..'\u30ff' } } || verticalCjk
                                                }
                                                val raw = grouped.sortedWith(compareBy<Bubble>({ it.area.top }, {
                                                    when {
                                                        webtoon -> it.area.left
                                                        japaneseDirection -> -it.area.right
                                                        else -> it.area.left
                                                    }
                                                }))
                                                if (translate && !ahead) status = when {
                                                    webtoon -> "Translating · webtoon order (top to bottom)"
                                                    japaneseDirection -> "Translating · right-to-left page order"
                                                    else -> "Translating · left-to-right page order"
                                                }
                                                if (pages[v] != id || !v.isShown) return
                                                phase = "Could not prepare dialogue"
                                                val panel = raw.map { it.text }
                                                if (source == "auto" && panel.isNotEmpty()) {
                                                    if (spanishPanel(panel)) spanishContext = true
                                                    else if (panel.any { line -> line.any(::isJapaneseCharacter) || hangul.containsMatchIn(line) }) spanishContext = false
                                                }
                                                val googleSource = when {
                                                    source != "auto" -> source
                                                    panel.any { hangul.containsMatchIn(it) } && panel.none { it.any(::isJapaneseCharacter) } -> "ko"
                                                    spanishContext && isLatinPanel(panel) -> "es"
                                                    else -> source
                                                }
                                                bubbles = if (inpaint != null && raw.isNotEmpty()) {
                                                    val areas = raw.map { item ->
                                                        val box = item.area
                                                        RectF(box.left / sx, (box.top - slice.top) / sy, box.right / sx, (box.bottom - slice.top) / sy).apply {
                                                            val bleed = (minOf(width(), height()) * .14f).coerceIn(4f, 10f)
                                                            inset(-bleed, -bleed)
                                                            check(intersect(0f, 0f, image.width.toFloat(), image.height.toFloat()))
                                                        }
                                                    }
                                                    if (!ahead) status = "Cleaning and translating…"
                                                    val lines = raw.map { it.text }
                                                    val (patches, translated) = coroutineScope {
                                                        phase = "Translation failed"
                                                        val repair = async {
                                                            try { inpaint.repair(image, areas) }
                                                            catch (e: CancellationException) { throw e }
                                                            catch (_: Exception) { throw VisionFailure("Bubble cleanup failed") }
                                                        }
                                                        val output = if (provider != null) {
                                                            provider.translateSegments(lines, googleSource, target)
                                                        } else lines.chunked(12).map { chunk ->
                                                            async {
                                                                val (text, detectedCode) = requests.withPermit { translator?.translate(chunk, target, source) ?: translateLines(chunk, target, googleSource, retryCjk = true) }
                                                                detectedCode?.let { detectedLanguage = org.koitharu.kotatsu.reader.ui.epub.NovelTranslationLanguages.nameOf(it) }
                                                                text
                                                            }
                                                        }.awaitAll().flatten()
                                                        repair.await() to output
                                                    }
                                                    check(translated.size == raw.size)
                                                    raw.mapIndexedNotNull { i, bubble ->
                                                        val replacement = translated[i].trim()
                                                        if (replacement.isBlank() || sameLettering(replacement, bubble.text)) return@mapIndexedNotNull null
                                                        val a = areas[i]
                                                        bubble.copy(area = RectF(a.left*sx, slice.top+a.top*sy, a.right*sx, slice.top+a.bottom*sy),
                                                            text = replacement, caps = allCaps(bubble.text), paper = if (patches[i].width == 1) Color.WHITE else interiorPaper(image, a), clean = patches[i])
                                                    }
                                                } else if (translate && vision == null && raw.isNotEmpty()) {
                                                    status = "Translating…"
                                                    raw.chunked(12).flatMap { group ->
                                                        val result = translator?.translate(group.map { it.text }, target, source) ?: translateLines(group.map { it.text }, target, googleSource)
                                                        detectedLanguage = result.second?.let(org.koitharu.kotatsu.reader.ui.epub.NovelTranslationLanguages::nameOf)
                                                        group.mapIndexedNotNull { i, item ->
                                                            val translated = result.first[i]
                                                            if (translated.isBlank() || sameLettering(translated, item.text)) null
                                                            else item.copy(text = translated, caps = allCaps(item.text))
                                                        }
                                                    }
                                                } else raw
                                                if (pages[v] != id) return
                                                if (!lemon && translate && vision == null && bubbles.isNotEmpty() && (target.startsWith("ko") || bubbles.none { hangul.containsMatchIn(it.text) })) savePageBand(v, band, source, target, bubbles)
                                            } finally { image.recycle() }
                                        }
                                        phase = "Could not display translation"
                                        cache.put(band, bubbles)
                                        currentCoroutineContext().ensureActive()
                                        if (translate && pages[v] == id && v.isShown) {
                                            attachTranslation(v, band, bubbles)
                                            cover?.let { pending ->
                                                // Keep the preview above both the page and the new lettering.
                                                v.overlay.remove(pending)
                                                v.overlay.add(pending)
                                                pending.reveal {
                                                    v.overlay.remove(pending)
                                                    layers.remove(v to pending)
                                                }
                                                cover = null
                                            }
                                            if (!ahead) status = if (bubbles.isEmpty()) "No text in this panel" else "Translating as you read"
                                        }
                                    } catch (e: CancellationException) { throw e }
                                    catch (e: Exception) {
                                        if (ahead && lemon) {
                                            // Retry once it is actually visible.
                                            retryAfter[band] = -1L
                                            return
                                        }
                                        if ((lemon || vision != null || translator != null) && translate) {
                                            // A bad preload must never cancel other pages or loop through paid retries.
                                            retryAfter[band] = Long.MAX_VALUE
                                            val reason = when {
                                                e is VisionFailure -> e.reason
                                                lemon -> phase
                                                translator != null -> "${translator.engine.title} translation failed"
                                                else -> visionFailureReason(e)
                                            }
                                            failures[band] = reason
                                            failedSection = reason
                                            status = reason
                                            return
                                        }
                                        status = "Could not read this panel. Check the script or connection."
                                        if (translate) retryAfter[band] = android.os.SystemClock.elapsedRealtime() + 1800 else if (!ahead) failed = true
                                    }
                                    finally {
                                        cover?.let { pending ->
                                            v.overlay.remove(pending)
                                            layers.remove(v to pending)
                                        }
                                    }
                                }
                                if (retryAfter[band] == -1L) {
                                    if (ahead) continue
                                    retryAfter.remove(band)
                                }
                                val prior = running[band]?.takeIf { it.isActive }
                                if (prior != null) {
                                    if (!translate && !ahead) speechJobs.add(prior)
                                } else if (android.os.SystemClock.elapsedRealtime() >= (retryAfter[band] ?: 0L)) {
                                    if (ahead) preload.add {
                                        running[band] = launch {
                                            lookAhead.withPermit { parallel.withPermit { processBand() } }
                                        }
                                    } else {
                                        val task = launch { parallel.withPermit { processBand() } }
                                        running[band] = task
                                        if (!translate) speechJobs.add(task)
                                    }
                                }
                            }
                        }
                        // Queue at most one speculative Advanced job. Recheck visibility before
                        // starting the next one so fast scrolling cannot leave a backlog.
                        if (!lemon) preload.forEach { it() }
                        else if (parallel.availablePermits > 0 && lookAhead.availablePermits > 0) {
                            preload.firstOrNull()?.invoke()
                        }
                        for (key in running.keys.toList()) {
                            if (key !in seen) running.remove(key)?.cancel()
                            else if (running[key]?.isCompleted == true) running.remove(key)
                        }
                        // Adjacent pager views can slide back into sight before the next poll.
                        // Keep their overlays only as long as both the binding and cache entry survive.
                        if (attached.isNotEmpty()) {
                            val retained = cache.snapshot().keys
                            val iterator = attached.iterator()
                            while (iterator.hasNext()) {
                                val (key, pair) = iterator.next()
                                val (view, drawable) = pair
                                if (pages[view] == key.id && (key in seen || key in retained)) continue
                                view.overlay.remove(drawable)
                                layers.remove(pair)
                                iterator.remove()
                            }
                        }
                        if (translate) {
                            retryAfter.keys.retainAll(seen)
                            if (failures.keys.retainAll(seen)) failedSection = failures.values.firstOrNull()
                            delay(if (webScroll) 100 else 220)
                            continue
                        }
                        while (speechJobs.any { !it.isCompleted } && before == activity.speechPosition()) delay(40)
                        if (before == null || before != activity.speechPosition() || lines.isEmpty()) continue
                        // Consume only visible results, in page order regardless of which scan finished first.
                        for ((band, startY, endY) in lines) {
                            val bubbles = cache.get(band) ?: continue
                            for ((index, bubble) in bubbles.withIndex()) {
                                if (bubble.area.centerY() !in startY..endY) continue
                                val key = Triple(band.id,band.row,index)
                                if (current.add(key) && key !in read) {
                                    lineOffsets[key] = words.sumOf { it.length + 1 }
                                    words.add(bubble.text)
                                }
                            }
                        }
                        if (words.isEmpty() && (failed || lines.any { cache.get(it.first) == null })) {
                            delay(500)
                            continue
                        }
                        val started = android.os.SystemClock.elapsedRealtime()
                        listening = true
                        status = if (words.isEmpty()) "Viewing scene" else speechFallback?.let { "$it · Reading on device" } ?: "Reading aloud…"
                        batch++
                        activity.openPageSpeech(words.joinToString("\n"), target, batch, resume = !wasPaused)
                        wasPaused = false
                        // A durable completion flag survives the gap between an engine callback
                        // and the next UI frame. A manual pause must never turn the page.
                        var retries = 0
                        var lastIndex = -1
                        var lastProgress = android.os.SystemClock.elapsedRealtime()
                        while (activity.tts.isAttached && activity.tts.completedBatch != batch &&
                            before == activity.speechPosition()) {
                            delay(80)
                            val now = android.os.SystemClock.elapsedRealtime()
                            val tts = activity.tts
                            val position = tts.position.value
                            if (tts.pausedByUser || (position?.index ?: -1) != lastIndex || tts.lastSpeechProgress > lastProgress) {
                                lastIndex = position?.index ?: -1
                                lastProgress = now
                            }
                            if (!tts.pausedByUser && tts.completedBatch != batch && before == activity.speechPosition() &&
                                (tts.failedBatch == batch || now - lastProgress > 45000)) {
                                if (retries++ < 2) {
                                    tts.recoverSpeech()
                                    lastProgress = now
                                } else {
                                    status = "Speech stopped. Tap Play to retry or scroll to the next panel."
                                    tts.pause()
                                    retries = 0
                                }
                            }
                        }
                        if (!activity.tts.isAttached) break
                        if (before != activity.speechPosition()) {
                            wasPaused = activity.tts.pausedByUser
                            val spoken = activity.tts.position.value?.takeIf { it.chapter == batch }?.start ?: 0
                            read = if (activity.tts.completedBatch == batch) current else
                                current.filterTo(mutableSetOf()) { it in read || (lineOffsets[it] ?: Int.MAX_VALUE) < spoken }
                            if (activity.tts.completedBatch != batch) activity.tts.pause()
                            continue
                        }
                        read = current
                        val dwell = if (webScroll) 4300L else 5400L
                        val until = maxOf(started+dwell,android.os.SystemClock.elapsedRealtime()+900L)
                        while (before == activity.speechPosition() && android.os.SystemClock.elapsedRealtime()<until) delay(100)
                        if (before != activity.speechPosition()) continue
                        if (!activity.tts.isAttached) break
                        if (activity.tts.completedBatch != batch) continue
                        // Never wait indefinitely for a failed scroll or a page that was still loading.
                        var attempts = 0
                        while (before == activity.speechPosition() && activity.tts.isAttached &&
                            activity.tts.completedBatch == batch) {
                            if (!activity.settings.isComicTtsAutoAdvance) {
                                status = "Scroll or turn the page to continue"
                                delay(100)
                                continue
                            }
                            if (activity.speechReady() && (attempts < 2 || webScroll && activity.canScrollSpeech())) {
                                activity.advanceSpeech()
                                attempts++
                            }
                            delay(if (attempts < 2) 120 else 450)
                        }
                        if (!activity.tts.isAttached) break
                        settled()
                        if (before.first != activity.speechChapter() && activity.tts.consumeSleepAtChapterEnd()) break
                    } while (isActive)
                } finally { reader?.close(); extraReader?.close(); latinReader?.close() }
                if (!translate) clear()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                clear()
                status = (e as? VisionFailure)?.reason ?: "Check the selected script, voice or translation connection."
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    localPipeline?.close()
                    cleanup?.close()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun render(v: SubsamplingScaleImageView, slice: Rect): Bitmap {
        val source = images[v] ?: error("Page not loaded")
        return withContext(Dispatchers.IO) {
            val region = Rect(slice)
            source.crop?.let { region.offset(it.left, it.top) }
            fun decode(stream: java.io.InputStream): Bitmap {
                val decoder = BitmapRegionDecoder.newInstance(stream, false) ?: error("Unsupported page")
                try {
                    check(region.intersect(0,0,decoder.width,decoder.height))
                    val config = BitmapFactory.Options()
                    while (region.width() / config.inSampleSize.coerceAtLeast(1) > 2000)
                        config.inSampleSize = config.inSampleSize.coerceAtLeast(1) * 2
                    return decoder.decodeRegion(region, config) ?: error("Empty region")
                } finally { decoder.recycle() }
            }
            val uri = source.uri
            if (uri.isZipUri()) readComicEntry(uri.schemeSpecificPart, requireNotNull(uri.fragment), ::decode)
            else checkNotNull(activity.contentResolver.openInputStream(uri)).use(::decode)
        }
    }

    // Detector bounds often include the frame. Sample the panel behind the letters,
    // since the surrounding artwork may be the opposite colour.
    private fun interiorPaper(bitmap: Bitmap, area: RectF): Int {
        val samples = IntArray(81)
        for (i in samples.indices) {
            val x = (area.left + (1 + i % 9) * area.width() / 10).toInt().coerceIn(0, bitmap.width - 1)
            val y = (area.top + (1 + i / 9) * area.height() / 10).toInt().coerceIn(0, bitmap.height - 1)
            samples[i] = Color.green(bitmap.getPixel(x, y))
        }
        samples.sort()
        return if (samples[40] >= 128) Color.WHITE else Color.BLACK
    }

    private fun surround(bitmap: Bitmap, r: Rect): Int {
        fun pixel(x: Int, y: Int) = bitmap.getPixel(x.coerceIn(0, bitmap.width-1), y.coerceIn(0, bitmap.height-1))
        val samples = (1..5).flatMap { i ->
            val x = r.left + i*r.width()/6
            val y = r.top + i*r.height()/6
            listOf(pixel(x, r.top-2), pixel(x, r.bottom+2), pixel(r.left-2, y), pixel(r.right+2, y))
        }
        return samples.sortedBy { Color.red(it)*3 + Color.green(it)*6 + Color.blue(it) }[samples.size / 2]
    }

    private suspend fun savePageBand(view: SubsamplingScaleImageView, band: Band, source: String, target: String, bubbles: List<Bubble>) = withContext(Dispatchers.IO) {
        val uri = images[view]?.uri?.toString().orEmpty()
        val key = "horizontal7|$selectedEngine|$quality|$localOnly|$readingLayout|$uri|${band.id}|${band.row}|$source|$target"
        val name = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        val folder = java.io.File(activity.cacheDir, "reader-lettering").apply { mkdirs() }
        val file = java.io.File(folder, "$name.json")
        val json = JSONArray()
        bubbles.forEach { bubble -> json.put(JSONObject().put("l", bubble.area.left).put("t", bubble.area.top).put("r", bubble.area.right)
            .put("b", bubble.area.bottom).put("text", bubble.text).put("paper", bubble.paper).put("caps", bubble.caps)) }
        file.writeText(json.toString())
        val all = folder.listFiles()?.filter { it.extension == "json" }.orEmpty()
        all.sortedBy { it.lastModified() }.take((all.size - 160).coerceAtLeast(0)).forEach { it.delete() }
    }

    private suspend fun loadPageBand(view: SubsamplingScaleImageView, band: Band, source: String, target: String): List<Bubble>? = withContext(Dispatchers.IO) {
        val uri = images[view]?.uri?.toString().orEmpty()
        val key = "horizontal7|$selectedEngine|$quality|$localOnly|$readingLayout|$uri|${band.id}|${band.row}|$source|$target"
        val name = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        val file = java.io.File(java.io.File(activity.cacheDir, "reader-lettering"), "$name.json")
        if (!file.isFile) return@withContext null
        runCatching {
            val json = JSONArray(file.readText())
            (0 until json.length()).map { i -> json.getJSONObject(i).let { item ->
                Bubble(RectF(item.getDouble("l").toFloat(), item.getDouble("t").toFloat(), item.getDouble("r").toFloat(), item.getDouble("b").toFloat()),
                    item.getString("text"), item.getInt("paper"), caps = item.optBoolean("caps"))
            } }
        }.getOrNull()
    }

    private fun recognizer(source: String) = when (source) {
        "hi" -> TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        "ja" -> TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
        "ko" -> TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        "zh" -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        "zh-TW" -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        "auto" -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        else -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private fun isJapaneseCharacter(char: Char): Boolean =
        char in '\u3040'..'\u30ff' || char in '\u3400'..'\u9fff'

    /** Merge vertically set CJK columns so one Japanese speech balloon becomes one translation. */
    private fun mergeVerticalColumns(input: List<Bubble>): List<Bubble> {
        val candidates = input.indices.filter { index ->
            val box = input[index].area
            box.height() >= box.width() * 1.15f && input[index].text.any(::isJapaneseCharacter)
        }
        if (candidates.size < 2) return input
        val remaining = candidates.toMutableSet()
        val merged = mutableListOf<Bubble>()
        while (remaining.isNotEmpty()) {
            val first = remaining.minBy { input[it].area.left }
            remaining.remove(first)
            val group = mutableListOf(first)
            var changed: Boolean
            do {
                changed = false
                val current = group.map { input[it] }
                val next = remaining.firstOrNull { candidate ->
                    val b = input[candidate].area
                    current.any { item ->
                        val a = item.area
                        val overlap = (minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)).coerceAtLeast(0f)
                        val verticalMatch = overlap / minOf(a.height(), b.height()).coerceAtLeast(1f) >= .52f
                        val gap = maxOf(0f, maxOf(a.left, b.left) - minOf(a.right, b.right))
                        val closeColumns = gap <= maxOf(a.width(), b.width()) * 1.65f
                        verticalMatch && closeColumns
                    }
                }
                if (next != null) { group += next; remaining -= next; changed = true }
            } while (changed)
            if (group.size < 2) continue
            val columns = group.map { input[it] }.sortedByDescending { it.area.centerX() }
            val bounds = RectF(columns.first().area)
            columns.drop(1).forEach { bounds.union(it.area) }
            val text = columns.joinToString("") { it.text.replace(Regex("\\s+"), "") }
            merged += Bubble(bounds, text, columns.first().paper)
        }
        val mergedIndices = candidates.filter { index -> merged.any { group ->
            group.area.contains(input[index].area.centerX(), input[index].area.centerY())
        } }.toSet()
        return input.filterIndexed { index, _ -> index !in mergedIndices } + merged
    }

    private val hangul = Regex("[가-힣ㄱ-ㅎㅏ-ㅣᄀ-ᇿ]")

    private suspend fun translateLines(lines: List<String>, target: String, source: String, retryCjk: Boolean = false): Pair<List<String>, String?> {
        val korean = lines.any { hangul.containsMatchIn(it) }
        val lang = when {
            source != "auto" -> source
            korean && lines.all { hangul.containsMatchIn(it) } -> "ko"
            else -> null
        }
        val result = request(lines, target, lang)
        if (target.substringBefore('-') != "es" && (lang == "es" || (lang == null && result.second == "es"))) {
            val unchanged = lines.indices.filter { sameLettering(lines[it], result.first[it]) && lines[it].any(Char::isLetter) }
            if (unchanged.isNotEmpty()) {
                val retryLines = unchanged.map { lines[it].lowercase(Locale.ROOT) }
                try {
                    val retry = request(retryLines, target, if (lang == "es" && retryLines == unchanged.map { lines[it] }) null else "es")
                    val outputs = result.first.toMutableList()
                    unchanged.forEachIndexed { i, index -> outputs[index] = retry.first[i] }
                    return outputs to "es"
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { /* Keep successful translations. */ }
            }
            return result.first to "es"
        }
        if (retryCjk && target.substringBefore('-') !in setOf("ja", "zh", "ko")) {
            val remaining = lines.indices.filter { i ->
                lines[i].any(::isJapaneseCharacter) && result.first[i].any(::isJapaneseCharacter)
            }
            if (remaining.isNotEmpty()) {
                val code = if (source.startsWith("zh") || result.second?.startsWith("zh") == true) "zh-CN" else "ja"
                try {
                    val retry = request(remaining.map { lines[it].replace(" ", "") }, target, code)
                    val corrected = result.first.toMutableList()
                    remaining.forEachIndexed { i, index ->
                        if (retry.first[i].count(::isJapaneseCharacter) < corrected[index].count(::isJapaneseCharacter))
                            corrected[index] = retry.first[i]
                    }
                    return corrected to code
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { return result }
            }
        }
        if (!korean || target.startsWith("ko")) return result
        // A repeat Google request with the same language and payload cannot improve the OCR.
        val whitespace = Regex("\\s+")
        val remaining = result.first.indices.filter {
            hangul.containsMatchIn(result.first[it]) && hangul.containsMatchIn(lines[it]) &&
                (lang != "ko" || lines[it].replace(whitespace, " ").trim() != lines[it].replace('\n', ' ').trim())
        }
        if (remaining.isEmpty()) return result
        val retry = request(remaining.map { lines[it].replace(whitespace, " ").trim() }, target, "ko")
        val corrected = result.first.toMutableList()
        remaining.forEachIndexed { i, index -> corrected[index] = retry.first[i] }
        return corrected to "ko"
    }

    private suspend fun recognizePanel(
        image: Bitmap, local: com.google.mlkit.vision.text.TextRecognizer?,
        supplement: com.google.mlkit.vision.text.TextRecognizer?, speech: Boolean,
        sx: Float, sy: Float, slice: Rect, top: Int, step: Int, pipeline: LemonReader? = null,
        quality: ScanQuality = ScanQuality.FAST, deviceOnly: Boolean = false,
        latinReader: com.google.mlkit.vision.text.TextRecognizer? = null,
    ): List<Bubble> {
        val results = mutableListOf<Bubble>()
        fun add(rect: RectF, text: String) {
            if (text.none(Char::isLetter) || promotion.containsMatchIn(text)) return
            val box = RectF(rect.left*sx, slice.top + rect.top*sy, rect.right*sx, slice.top + rect.bottom*sy)
            if (box.centerY() < top || box.centerY() >= top + step) return
            if (results.any { old ->
                    val overlap = RectF(old.area)
                    overlap.intersect(box) && overlap.width()*overlap.height() >
                        .44f * minOf(box.width()*box.height(), old.area.width()*old.area.height())
                }) return
            val paper = if (speech) 0 else surround(image, Rect(rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt()))
            results.add(Bubble(box, text, paper))
        }
        suspend fun scan(engine: com.google.mlkit.vision.text.TextRecognizer, angle: Float, scale: Float = 1f, inverted: Boolean = false) {
            val transform = Matrix().apply { setScale(scale, scale); postRotate(angle) }
            val matrix = Matrix(transform)
            val bounds = RectF(0f, 0f, image.width.toFloat(), image.height.toFloat())
            matrix.mapRect(bounds)
            matrix.postTranslate(-bounds.left, -bounds.top)
            val inverse = Matrix()
            matrix.invert(inverse)
            val input = if (inverted) withContext(Dispatchers.Default) {
                val inverseInk = ColorMatrixColorFilter(floatArrayOf(
                    -1f,0f,0f,0f,255f, 0f,-1f,0f,0f,255f, 0f,0f,-1f,0f,255f, 0f,0f,0f,1f,0f
                ))
                Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888).also {
                    Canvas(it).drawBitmap(image, 0f, 0f, Paint().apply { colorFilter = inverseInk })
                }
            } else if (angle == 0f && scale == 1f) image else withContext(Dispatchers.Default) {
                Bitmap.createBitmap(image, 0, 0, image.width, image.height, transform, true)
            }
            try {
                val task = CompletableDeferred<com.google.mlkit.vision.text.Text>()
                engine.process(InputImage.fromBitmap(input, 0))
                    .addOnSuccessListener { task.complete(it) }
                    .addOnFailureListener { task.completeExceptionally(it) }
                    .addOnCanceledListener { task.completeExceptionally(IllegalStateException("OCR interrupted")) }
                val recognized = withContext(NonCancellable) { task.await() }
                currentCoroutineContext().ensureActive()
                for (block in recognized.textBlocks) {
                    val lines = block.lines.filterNot { promotion.containsMatchIn(it.text) }
                    if (lines.isEmpty()) continue
                    fun submit(bounds: Rect, words: String) {
                        val rect = RectF(bounds)
                        inverse.mapRect(rect)
                        if (!rect.intersect(0f, 0f, image.width.toFloat(), image.height.toFloat())) return
                        if (angle == 0f || words.count(Char::isLetter) >= 3) add(rect, words)
                    }
                    if (lines.size != block.lines.size || (pipeline != null && lines.size > 1 &&
                            lines.any { hangul.containsMatchIn(it.text) })) {
                        for (line in lines) submit(line.boundingBox ?: continue, line.text.trim())
                    } else {
                        submit(block.boundingBox ?: continue, lines.joinToString(if (script == "ja" || script.startsWith("zh")) "" else " ") { it.text.trim() })
                    }
                }
            } finally { if (input !== image) input.recycle() }
        }
        val engine = local ?: supplement
        if (engine != null) {
            try {
                scan(engine, 0f)
                var detailReader = engine
                if (latinReader != null && isLatinPanel(results.map { it.text })) {
                    detailReader = latinReader
                    val initial = results.toList()
                    results.clear()
                    try { scan(latinReader, 0f) } finally {
                        for (item in initial) if (results.none { RectF.intersects(it.area, item.area) }) results.add(item)
                    }
                }
                if (!speech && quality != ScanQuality.FAST) {
                    val maxSide = maxOf(image.width, image.height)
                    val zoom = minOf(if (quality == ScanQuality.CAREFUL) 1.75f else 1.3f, 2800f / maxSide)
                    if (zoom > 1f) scan(detailReader, 0f, zoom)
                    if (pipeline != null && (script == "ko" || results.any { hangul.containsMatchIn(it.text) })) {
                        scan(detailReader, 0f, inverted = true)
                    }
                    if (quality == ScanQuality.CAREFUL) {
                        scan(detailReader, 12f)
                        scan(detailReader, -12f)
                    }
                }
                if (speech && results.size <= 3) {
                    scan(engine, 14f)
                    if (results.isEmpty()) scan(engine, -14f)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (local != null && results.isEmpty()) throw e }
        }
        if (pipeline != null) {
            val local = results.map { bubble ->
                val r = bubble.area
                RectF(r.left / sx, (r.top - slice.top) / sy, r.right / sx, (r.bottom - slice.top) / sy) to bubble.text
            }
            results.clear()
            val side = when (quality) {
                ScanQuality.FAST -> 736
                ScanQuality.BALANCED -> 960
                ScanQuality.CAREFUL -> 1440
            }
            pipeline.read(image, local, side, promotion).forEach { (box, words) -> add(box, words) }
            return results
        }
        val confident = if (speech) results.any { it.text.count(Char::isLetter) >= 3 } else results.any { hangul.containsMatchIn(it.text) || it.text.any(::isJapaneseCharacter) }
        if (!deviceOnly && local == null && !confident) {
            val fallback = try {
                withTimeoutOrNull(3500L) { PageLens.read(image) }.orEmpty()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { emptyList() }
            if (fallback.isNotEmpty()) {
                val initial = results.toList()
                results.clear()
                fallback.forEach { add(it.bounds, it.text) }
                for (item in initial) if (results.none { RectF.intersects(it.area, item.area) }) results.add(item)
            }
        }
        return results
    }

    private suspend fun request(lines: List<String>, target: String, source: String?): Pair<List<String>, String?> = withContext(Dispatchers.IO) {
        // Streamlah uses Google's Chrome translation endpoint for ordered per-bubble results. It returns one item
        // per q, which avoids splitting a translated paragraph on newlines and losing bubble alignment.
        val form = FormBody.Builder().apply { lines.forEach { add("q", it.replace('\n', ' ').trim()) } }.build()
        val sourceCode = when (source) {
            "zh-TW" -> "zh-TW"
            "zh-CN" -> "zh-CN"
            else -> source?.substringBefore('-')?.takeIf { it.isNotBlank() } ?: "auto"
        }
        val url = "https://clients5.google.com/translate_a/t?client=dict-chrome-ex&sl=$sourceCode&tl=$target"
        val request = Request.Builder().url(url).header("Origin", "https://translate.google.com").post(form).build()
        client.newCall(request).await().use { response ->
            check(response.isSuccessful) { "Google Translate returned ${response.code}" }
            val json = JSONArray(response.body.string())
            check(json.length() == lines.size) { "Translator returned a different number of bubbles" }
            var detected: String? = null
            val translated = (0 until json.length()).map { i ->
                val item = json.optJSONArray(i)
                if (item == null) json.optString(i).also { if (it.isBlank() && lines[i].isNotBlank()) error("Empty translation") }
                else {
                    val value = item.optString(0)
                    val language = item.optString(1).takeIf(String::isNotBlank)
                    if (detected == null) detected = language
                    check(value.isNotBlank() || lines[i].isBlank()) { "Empty translation" }
                    value
                }
            }
            translated to detected
        }
    }

    private class PendingPage(
        val view: SubsamplingScaleImageView, val page: Long, val slice: Rect,
        val top: Int, val bottom: Int, val preview: Bitmap,
    ) : Drawable() {
        companion object {
            // Repeated filtered reductions average nearby pixels instead of sampling
            // isolated dots of ink. Only the tiny final bitmap survives OCR.
            fun preview(source: Bitmap): Bitmap {
                var bitmap = source
                val target = (source.width / 16).coerceIn(24, 96)
                while (bitmap.width > target || bitmap.height > 192) {
                    val next = Bitmap.createScaledBitmap(bitmap, maxOf(1, bitmap.width / 2),
                        maxOf(1, bitmap.height / 2), true)
                    if (bitmap !== source) bitmap.recycle()
                    bitmap = next
                }
                return if (bitmap === source) source.copy(Bitmap.Config.ARGB_8888, false) else bitmap
            }
        }

        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        fun reveal(done: () -> Unit) {
            ValueAnimator.ofInt(255, 0).apply {
                duration = 340L
                addUpdateListener {
                    paint.alpha = it.animatedValue as Int
                    invalidateSelf()
                }
                doOnEnd { done() }
                start()
            }
        }

        override fun draw(canvas: Canvas) {
            if (!view.isReady || pages[view] != page) return
            val a = view.sourceToViewCoord(0f, slice.top.toFloat()) ?: return
            val b = view.sourceToViewCoord(view.sWidth.toFloat(), slice.bottom.toFloat()) ?: return
            val scale = (b.y - a.y) / slice.height()
            val saved = canvas.save()
            canvas.clipRect(a.x, a.y + (top - slice.top) * scale, b.x, b.y - (slice.bottom - bottom) * scale)
            canvas.drawBitmap(preview, null, RectF(a.x, a.y, b.x, b.y), paint)
            canvas.restoreToCount(saved)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private class Letters(val view: SubsamplingScaleImageView, val page: Long, val labels: List<Bubble>, val lettering: Typeface,
        val letterCase: ComicCase, val letterScale: Float, val inkColor: Int, val locale: Locale) : Drawable() {
        private val paper = Paint().apply { color = Color.WHITE }
        private data class Patch(val area: RectF, val layout: StaticLayout, val color: Int, val clean: Bitmap? = null)
        private var patches = emptyList<Patch>()
        private var lastWidth = 0

        // Lay out at fit-to-width once. Panning and zooming then move the text with the artwork.
        private fun isCjkGlyph(ch: Char) = ch.code in 0x3000..0x9fff || ch.code in 0xac00..0xd7af

        private fun typeset(): List<Patch> {
            val pageWidth = view.width.toFloat()
            val scale = pageWidth / view.sWidth
            val pageHeight = view.sHeight * scale
            val unit = minOf(view.resources.displayMetrics.density, pageWidth / 320f)
            val occupied = mutableListOf<Patch>()
            for ((box, raw, ground, clean, caps) in labels) {
                val text = letterCase.format(raw, caps, locale).replace(Regex("\\s+"), " ").trim()
                if (text.isEmpty()) continue
                val original = RectF(box.left*scale,box.top*scale,box.right*scale,box.bottom*scale)
                val arabic = locale.language == "ar" || text.any { it in '\u0600'..'\u06ff' }
                val direction = if (arabic) android.text.TextDirectionHeuristics.RTL else android.text.TextDirectionHeuristics.FIRSTSTRONG_LTR
                val ink = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                    textLocale = locale
                    color = if (inkColor != 0) inkColor else if (androidx.core.graphics.ColorUtils.calculateLuminance(ground) > .38) Color.BLACK else Color.WHITE
                    typeface = lettering
                    textSize = 13f*unit*letterScale
                }
                if (clean != null) {
                    val padding = ((if (clean.width == 1) .96f else .80f) * letterScale.coerceAtLeast(1f)).coerceAtMost(.98f)
                    val inner = (original.width() * padding).toInt().coerceAtLeast(1)
                    val wordWidth = text.split(' ').filter { word -> word.length <= 12 && word.none(::isCjkGlyph) }
                        .maxOfOrNull { ink.measureText(it) } ?: 0f
                    fun fit(size: Float): StaticLayout {
                        ink.textSize = size
                        return StaticLayout.Builder.obtain(text, 0, text.length, ink, inner)
                            .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER)
                            .setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED)
                            .setTextDirection(direction).setIncludePad(arabic).build()
                    }
                    var low = 1f
                    var high = if (wordWidth > 0f) minOf(17f * unit * letterScale.coerceAtLeast(1f), ink.textSize * inner / wordWidth)
                        .coerceAtLeast(1f) else 17f * unit * letterScale.coerceAtLeast(1f)
                    repeat(8) {
                        val mid = (high + low) / 2
                        if (fit(mid).height <= original.height() * padding) low = mid else high = mid
                    }
                    occupied.add(Patch(original, fit(low * letterScale.coerceAtMost(1f)), ground, clean))
                    continue
                }
                val longest = Regex("[\\p{L}\\p{N}'’-]+").findAll(text)
                    .filter { token -> token.value.none { it.code in 0x3000..0x9fff } }
                    .maxOfOrNull { ink.measureText(it.value) } ?: 0f
                val ideal = kotlin.math.sqrt(ink.measureText(text)*ink.textSize*1.65f)
                val pad = 4f*unit
                val width = maxOf(original.width(),longest+2*pad+2,ideal.coerceAtMost(pageWidth*.36f)+2*pad)
                    .coerceAtMost(maxOf(original.width(),pageWidth*.58f)).coerceAtMost(pageWidth)
                val inner = (width-2*pad).toInt().coerceAtLeast(1)
                fun wrap() = StaticLayout.Builder.obtain(text,0,text.length,ink,inner)
                    .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER)
                    .setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED)
                    .setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE)
                    .setTextDirection(direction).setIncludePad(arabic).build()
                if (longest>inner) ink.textSize *= (inner/longest).coerceAtLeast(.85f)
                val layout = wrap()
                val height = maxOf(original.height(),layout.height+2*pad)
                val x = (original.centerX()-width/2).coerceIn(0f,pageWidth-width)
                val y = (original.centerY()-height/2).coerceIn(0f,(pageHeight-height).coerceAtLeast(0f))
                val area = RectF(x,y,x+width,y+height)
                val offsets = mutableListOf(0f to 0f)
                for (other in occupied) {
                    val r = other.area
                    offsets.add(r.right+unit-x to 0f)
                    offsets.add(r.left-width-unit-x to 0f)
                    offsets.add(0f to r.bottom+unit-y)
                    offsets.add(0f to r.top-height-unit-y)
                }
                val chosen = offsets.sortedBy { (dx,dy) -> dx*dx+dy*dy }.firstOrNull { (dx,dy) ->
                    val moved = RectF(area).apply { offset(dx,dy) }
                    moved.left>=0 && moved.top>=0 && moved.right<=pageWidth && moved.bottom<=pageHeight &&
                        occupied.none { RectF.intersects(it.area,moved) }
                }
                if (chosen!=null) area.offset(chosen.first,chosen.second)
                occupied.add(Patch(area,layout,ground))
            }
            return occupied
        }

        override fun draw(canvas: Canvas) {
            if (!view.isReady || pages[view]!=page || view.width<=0 || view.sWidth<=0) return
            val origin = view.sourceToViewCoord(0f,0f) ?: return
            val end = view.sourceToViewCoord(view.sWidth.toFloat(),0f) ?: return
            if (lastWidth!=view.width) {
                patches=typeset()
                lastWidth=view.width
            }
            val zoom=(end.x-origin.x)/view.width
            canvas.save()
            canvas.translate(origin.x,origin.y)
            canvas.scale(zoom,zoom)
            // Paint every repair before drawing lettering so overlapping mask margins
            // cannot erase the end of a neighbouring translation.
            for ((area,_,ground,clean) in patches) {
                paper.color=ground
                val radius=minOf(area.width(),area.height())*.14f
                if (clean == null) canvas.drawRoundRect(area,radius,radius,paper)
                else canvas.drawBitmap(clean, null, area, paper.apply { isFilterBitmap = true })
            }
            for ((area,layout) in patches) {
                canvas.save()
                canvas.translate(area.centerX()-layout.width/2f,area.centerY()-layout.height/2f)
                layout.draw(canvas)
                canvas.restore()
            }
            canvas.restore()
        }
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(filter: ColorFilter?) = Unit
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
}
