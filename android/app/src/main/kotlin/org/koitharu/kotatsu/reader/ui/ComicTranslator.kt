package org.koitharu.kotatsu.reader.ui

import android.content.Context
import android.graphics.Typeface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.parsers.util.await
import org.koitharu.kotatsu.sync.backend.SecretStore
import java.io.File

internal enum class ComicEngine(val title: String, val keyed: Boolean = false) {
    GOOGLE("Google Translate"), AI("Gemini / compatible AI"),
    MICROSOFT("Microsoft Translator", true), CAIYUN("Caiyun · Chinese", true), DEEPL("DeepL", true);

    val secret get() = "comic_key_${name.lowercase()}"
}

internal enum class ScanQuality(val label: String, val hint: String) {
    FAST("Fastest", "One pass at page size. Best for clear, horizontal text."),
    BALANCED("Balanced", "Check small lettering again at a larger size. Keep the first reading where lines overlap."),
    CAREFUL("Careful", "Read a larger copy and check tilted lettering from both angles. Uses more time and memory."),
}

internal fun comicTypeface(ctx: Context, font: String): Typeface = when (font) {
    "Serif" -> Typeface.SERIF
    "Sans" -> Typeface.SANS_SERIF
    "Monospace" -> Typeface.MONOSPACE
    "Custom" -> runCatching { Typeface.createFromFile(File(ctx.noBackupFilesDir, "comic.font")) }.getOrDefault(Typeface.DEFAULT_BOLD)
    else -> Typeface.DEFAULT_BOLD
}

internal fun serviceLanguage(engine: ComicEngine, code: String, target: Boolean): String {
    val base = code.substringBefore('-').lowercase()
    val traditional = code.equals("zh-TW", true) || code.equals("zh-Hant", true)
    return when (engine) {
        ComicEngine.MICROSOFT -> if (traditional) "zh-Hant" else if (base == "zh") "zh-Hans" else base
        ComicEngine.CAIYUN -> if (traditional) "zh-Hant" else base
        ComicEngine.DEEPL -> when {
            !target -> base.uppercase()
            traditional -> "ZH-HANT"
            base == "zh" -> "ZH-HANS"
            base == "en" -> if (code.equals("en-GB", true)) "EN-GB" else "EN-US"
            base == "pt" -> if (code.equals("pt-PT", true)) "PT-PT" else "PT-BR"
            else -> base.uppercase()
        }
        else -> code
    }
}

internal class ComicTranslator(val engine: ComicEngine, private val key: String, private val region: String) {
    companion object {
        private val http by lazy { OkHttpClient.Builder().followRedirects(false).retryOnConnectionFailure(false).build() }
        suspend fun load(ctx: Context, engine: ComicEngine): ComicTranslator? = withContext(Dispatchers.IO) {
            if (!engine.keyed) return@withContext null
            val key = SecretStore(ctx.applicationContext).get(engine.secret)
            if (key.isNullOrBlank()) throw VisionFailure("Add a ${engine.title} API key in Translate")
            ComicTranslator(engine, key, ctx.getSharedPreferences("reader_languages", 0).getString("azure_region", "").orEmpty())
        }
    }

    internal fun build(lines: List<String>, target: String, source: String?): Request {
        val to = serviceLanguage(engine, target, true)
        val from = source?.takeUnless { it == "auto" }?.let { serviceLanguage(engine, it, false) }
        val request = Request.Builder()
        val body = when (engine) {
            ComicEngine.MICROSOFT -> {
                request.url("https://api.cognitive.microsofttranslator.com/translate?api-version=3.0&to=$to" +
                    (from?.let { "&from=$it" } ?: ""))
                    .header("Ocp-Apim-Subscription-Key", key)
                if (region.isNotBlank()) request.header("Ocp-Apim-Subscription-Region", region)
                JSONArray(lines.map { JSONObject().put("Text", it) }).toString()
            }
            ComicEngine.DEEPL -> {
                val host = if (key.endsWith(":fx")) "api-free" else "api"
                request.url("https://$host.deepl.com/v2/translate").header("Authorization", "DeepL-Auth-Key $key")
                JSONObject().put("text", JSONArray(lines)).put("target_lang", to).putOpt("source_lang", from).toString()
            }
            ComicEngine.CAIYUN -> {
                request.url("https://api.interpreter.caiyunai.com/v1/translator").header("X-Authorization", "token $key")
                JSONObject().put("source", JSONArray(lines)).put("trans_type", "${from ?: "auto"}2$to")
                    .put("detect", from == null).put("media", "text").toString()
            }
            else -> error("Unsupported service")
        }
        return request.post(body.toRequestBody("application/json".toMediaType())).build()
    }

    internal fun parse(raw: String, count: Int, source: String?): Pair<List<String>, String?> {
        val rows = when (engine) {
            ComicEngine.MICROSOFT -> JSONArray(raw)
            ComicEngine.DEEPL -> JSONObject(raw).getJSONArray("translations")
            else -> JSONObject(raw).getJSONArray("target")
        }
        if (rows.length() != count) throw VisionFailure("${engine.title} returned incomplete results")
        var detected = source
        val text = List(count) { i ->
            val row = rows.optJSONObject(i)
            val value = when (engine) {
                ComicEngine.MICROSOFT -> {
                    if (detected == null) detected = row?.optJSONObject("detectedLanguage")?.optString("language")
                    requireNotNull(row).getJSONArray("translations").getJSONObject(0).getString("text")
                }
                ComicEngine.DEEPL -> {
                    if (detected == null) detected = row?.optString("detected_source_language")?.lowercase()
                    requireNotNull(row).getString("text")
                }
                else -> rows.getString(i)
            }
            if (value.isBlank()) throw VisionFailure("${engine.title} returned empty text")
            value
        }
        return text to detected
    }

    suspend fun translate(lines: List<String>, target: String, source: String?) = withContext(Dispatchers.IO) {
        http.newCall(build(lines, target, source)).await().use { result ->
            if (!result.isSuccessful) throw VisionFailure(engine.title + when (result.code) {
                401, 403 -> " rejected the key or region"
                429, 456 -> " reached its usage limit"
                else -> " failed (${result.code}). Check the language pair"
            })
            parse(result.body.string(), lines.size, source)
        }
}
}
