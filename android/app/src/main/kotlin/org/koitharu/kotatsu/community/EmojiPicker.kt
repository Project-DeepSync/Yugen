package org.koitharu.kotatsu.community

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File

private data class Glyph(val category: String, val value: String, val image: Any, val name: String)
private val reference = Regex("""!\[:([a-z0-9_]{2,32}):]\(emoji/\1\.png\)""")

internal const val EMOJI_REPO = "Project-DeepSync/Yugen"
internal const val EMOJI_FOLDER = "android/app/src/main/assets/emoji"

private object EmojiPack {
	private const val base = "https://raw.githubusercontent.com/$EMOJI_REPO/main/$EMOJI_FOLDER/"
	private val client = OkHttpClient.Builder().followRedirects(false).build()
	private val mutex = Mutex()
	private var lastCheck = 0L
	private var standard: List<Glyph>? = null
	var approved by mutableStateOf<Map<String,Any>>(mapOf("yugen" to "file:///android_asset/emoji/yugen.png"))
		private set

	suspend fun standard(ctx: Context) = withContext(Dispatchers.IO) {
		standard ?: try {
			ctx.assets.open("twemoji/index.txt").bufferedReader().useLines { lines ->
				lines.mapNotNull { line ->
					val fields = line.split('|', limit = 4)
					if (fields.size != 4 || fields.any { it.isBlank() }) return@mapNotNull null
					val (group, symbol, key, name) = fields
					Glyph(group, symbol, "file:///android_asset/twemoji/$key.png", name)
				}.distinctBy { it.value }.toList().also { standard = it }
			}
		} catch (_: java.io.IOException) {
			emptyList<Glyph>()
		}
	}

	private fun names(raw: String): List<String> {
		val array = JSONArray(raw)
		return (0 until minOf(array.length(), 250)).map { array.getString(it) }
			.filter { it.matches(Regex("[a-z0-9_]{2,32}")) }.distinct()
	}

	private fun download(path: String, limit: Int): ByteArray {
		return client.newCall(Request.Builder().url(path).build()).execute().use { response ->
			check(response.isSuccessful)
			val source = response.body.source()
			check(!source.request(limit + 1L))
			source.readByteArray()
		}
	}

	suspend fun sync(ctx: Context, force: Boolean = false): Boolean = mutex.withLock {
		if (!force && System.currentTimeMillis() - lastCheck < 3600000L) return true
		lastCheck = System.currentTimeMillis()
		val folder = File(ctx.noBackupFilesDir, "approved_emoji")
		val index = File(folder, "index.json")
		val bundled = withContext(Dispatchers.IO) {
			folder.mkdirs()
			names(ctx.assets.open("emoji/index.json").bufferedReader().use { it.readText() })
				.associateWith { "file:///android_asset/emoji/$it.png" }
		}
		val cached = withContext(Dispatchers.IO) {
			runCatching { names(index.readText()) }.getOrDefault(emptyList())
				.associateWith { File(folder, "$it.png") }.filterValues { it.isFile }
		}
		approved = cached + bundled
		try {
			val pack = withContext(Dispatchers.IO) {
				val directory = JSONArray(download("https://api.github.com/repos/$EMOJI_REPO/contents/$EMOJI_FOLDER?ref=main", 1024 * 1024).decodeToString())
				val filesList = JSONArray()
				for (i in 0 until directory.length()) {
					val entry = directory.getJSONObject(i)
					val name = entry.getString("name")
					if (name.endsWith(".png") && entry.optString("type") == "file" && entry.optLong("size") in 1..131072) {
						filesList.put(name.removeSuffix(".png"))
					}
				}
				val raw = filesList.toString()
				val files = (names(raw) - bundled.keys).associateWith { key ->
					ensureActive()
					val file = File(folder,"$key.png")
					if (!file.exists()) {
						val bytes = download(base + "$key.png", 128 * 1024)
						val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
						BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
						require(options.outMimeType == "image/png" && options.outWidth in 1..512 && options.outWidth == options.outHeight)
						val temp = File(folder, "$key.tmp")
						temp.writeBytes(bytes)
						check(temp.renameTo(file))
					}
					file
				}
				val temp = File(folder, "index.tmp")
				temp.writeText(raw)
				check(temp.renameTo(index))
				files
			}
			approved = pack + bundled
			true
		} catch (e: CancellationException) { lastCheck = 0; throw e }
		catch (_: Exception) { false }
	}
}

@Composable
internal fun EmojiText(body: String, color: Color, maxLines: Int) {
	val ctx = LocalContext.current
	val matches = remember(body) { reference.findAll(body).take(64).toList() }
	if (matches.isEmpty()) {
		Text(body, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
		return
	}
	LaunchedEffect(Unit) { EmojiPack.sync(ctx.applicationContext) }
	val pack = EmojiPack.approved
	val size = if (matches.singleOrNull()?.value == body) 40.sp else 1.35.em
	val inline = mutableMapOf<String,InlineTextContent>()
	val text = buildAnnotatedString {
		var start = 0
		for (match in matches) {
			append(body.substring(start, match.range.first))
			val name = match.groupValues[1]
			val model = pack[name]
			if (model != null) {
				inline[name] = InlineTextContent(Placeholder(size, size, PlaceholderVerticalAlign.TextCenter)) {
					AsyncImage(model, name, Modifier.fillMaxSize())
				}
				appendInlineContent(name, ":$name:")
			} else append(":$name:")
			start = match.range.last + 1
		}
		append(body.substring(start))
	}
	Text(text, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis, inlineContent = inline)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EmojiPicker(close: () -> Unit, select: (String) -> Unit) {
	val ctx = LocalContext.current
	var query by remember { mutableStateOf("") }
	var category by remember { mutableStateOf("Faces") }
	var catalog by remember { mutableStateOf(emptyList<Glyph>()) }
	var offline by remember { mutableStateOf(false) }
	var refresh by remember { mutableIntStateOf(0) }
	LaunchedEffect(Unit) {
		catalog = EmojiPack.standard(ctx.applicationContext)
		if (catalog.isEmpty() && category == "Faces") category = "Community"
	}
	LaunchedEffect(category, refresh) {
		if (category == "Community") offline = !EmojiPack.sync(ctx.applicationContext, refresh > 0)
	}
	val approved = EmojiPack.approved
	val options = remember(catalog, approved, category, query) {
		val custom = approved.map { (name, image) -> Glyph("Community", "![:$name:](emoji/$name.png)", image, name) }
		if (query.isBlank()) (custom + catalog).filter { it.category == category }
		else (custom + catalog).filter { it.name.contains(query.trim(), true) || it.value == query }
	}
	ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
		Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp)) {
			OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
				placeholder = { Text("Search emoji") }, shape = MaterialTheme.shapes.extraLarge)
			Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
				for (group in listOf("Community","Faces","Hands","Hearts","Nature","Food","More")) {
					FilterChip(category == group && query.isBlank(), { category = group; query = "" }, { Text(group) })
				}
			}
			if (category == "Community" && query.isBlank()) {
				Row(Modifier.horizontalScroll(rememberScrollState())) {
					TextButton({
						val link = Uri.parse("https://github.com/Project-DeepSync/Yugen/issues/new?template=emoji.yml")
						runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, link)) }
					}) { Text("Submit on GitHub") }
					TextButton({ refresh++ }) { Text("Refresh") }
					AdminEmojiButton { refresh++ }
				}
				Text(if (offline) "Showing saved emoji. The online pack is unavailable." else "Submissions are public and reviewed before inclusion.",
					style = MaterialTheme.typography.bodySmall)
			}
			key(category, query) {
				LazyVerticalGrid(GridCells.Adaptive(48.dp), Modifier.heightIn(max = 300.dp)) {
					items(options, key = { it.value }) { glyph ->
						Box(Modifier.height(52.dp).clickable { select(glyph.value) }, contentAlignment = Alignment.Center) {
							AsyncImage(glyph.image, glyph.name, Modifier.size(34.dp))
						}
					}
				}
			}
			Text("Twemoji · Twitter and contributors · CC BY 4.0", style = MaterialTheme.typography.labelSmall,
				modifier = Modifier.padding(vertical = 12.dp))
		}
	}
}
