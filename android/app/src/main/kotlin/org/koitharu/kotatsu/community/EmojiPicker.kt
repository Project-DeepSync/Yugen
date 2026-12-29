package org.koitharu.kotatsu.community

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.koitharu.kotatsu.R
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalUriHandler
import dagger.hilt.android.EntryPointAccessors
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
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

internal data class Glyph(val category: String, val value: String, val image: Any, val name: String)
private val reference = Regex("""!\[:([a-z0-9_]{2,32}):]\(emoji/\1\.(?:gif|png)\)|${publicReference.pattern}""")

internal const val EMOJI_REPO = "Project-DeepSync/Yugen"
internal const val EMOJI_FOLDER = "android/app/src/main/assets/emoji"

private fun String.emojiFile() = if (endsWith(".gif")) this else "$this.png"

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
		return (0 until minOf(array.length(), 1000)).map { array.getString(it) }
			.filter { it.matches(Regex("[a-z0-9_]{2,32}(?:[.]gif)?")) }.distinct()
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
				.associateWith { File(folder, it.emojiFile()) }.filterValues { it.isFile }.mapKeys { it.key.removeSuffix(".gif") }
		}
		approved = cached + bundled
		try {
			val pack = withContext(Dispatchers.IO) {
				val directory = JSONArray(download("https://api.github.com/repos/$EMOJI_REPO/contents/$EMOJI_FOLDER?ref=main", 2 * 1024 * 1024).decodeToString())
				val filesList = JSONArray()
				for (i in 0 until directory.length()) {
					val entry = directory.getJSONObject(i)
					val name = entry.getString("name")
					if ((name.endsWith(".png") || name.endsWith(".gif")) && entry.optString("type") == "file" && entry.optLong("size") in 1..262144) {
						filesList.put(name.removeSuffix(".png"))
					}
				}
				val raw = filesList.toString()
				val files = (names(raw) - bundled.keys).associateWith { key ->
					ensureActive()
					val file = File(folder,key.emojiFile())
					if (!file.exists()) {
						val bytes = download(base + key.emojiFile(), 256 * 1024)
						val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
						BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
						if (key.endsWith(".gif")) {
							require(options.outMimeType == "image/gif" && options.outWidth in 1..256 && options.outHeight in 1..256)
						} else require(options.outMimeType == "image/png" && options.outWidth in 1..512 && options.outWidth == options.outHeight)
						val temp = File(folder, "$key.tmp")
						temp.writeBytes(bytes)
						check(temp.renameTo(file))
					}
					file
				}
				val temp = File(folder, "index.tmp")
				temp.writeText(raw)
				check(temp.renameTo(index))
				files.mapKeys { it.key.removeSuffix(".gif") }
			}
			approved = pack + bundled
			true
		} catch (e: CancellationException) { lastCheck = 0; throw e }
		catch (_: Exception) { false }
	}
}

private val emojiSequence = Regex("""(?:[0-9#*]️?⃣|[🇦-🇿]{2}|[🀀-🫿☀-➿©®™❤⭐⬛⬜]️?[🏻-🏿]?(?:‍[🀀-🫿☀-➿]️?[🏻-🏿]?)*)""")

internal fun largeEmojiMessage(body: String): Boolean {
	val rest = reference.replace(body, "").trim()
	if (rest.isEmpty()) return body.isNotBlank()
	return emojiSequence.replace(rest, "").isBlank()
}

@Composable
internal fun EmojiText(body: String, color: Color, maxLines: Int) {
	val ctx = LocalContext.current
	val matches = remember(body) { reference.findAll(body).take(64).toList() }
	val large = remember(body) { largeEmojiMessage(body) }
	if (matches.isEmpty()) {
		if (large) Text(body, fontSize = 44.sp, lineHeight = 54.sp, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
		else Text(body, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
		return
	}
	var providers by remember { mutableStateOf(emptyMap<String, Glyph>()) }
	LaunchedEffect(body) {
		if (matches.any { it.value.startsWith(":") }) providers = publicCatalog(ctx.applicationContext).associateBy { it.value }
		if (matches.any { it.value.startsWith("!") }) EmojiPack.sync(ctx.applicationContext)
	}
	val pack = EmojiPack.approved
	val size = if (large) 48.sp else 1.35.em
	val inline = mutableMapOf<String,InlineTextContent>()
	val text = buildAnnotatedString {
		var start = 0
		for (match in matches) {
			append(body.substring(start, match.range.first))
			val external = match.value.startsWith(":")
			val name = if (external) match.value.trim(':') else match.groupValues[1]
			val model = if (external) providers[match.value]?.image else pack[name]
			if (model != null && (model !is File || !external || model.exists())) {
				inline[name] = InlineTextContent(Placeholder(size, size, PlaceholderVerticalAlign.TextCenter)) {
					AsyncImage(model, name, Modifier.fillMaxSize())
				}
				appendInlineContent(name, ":$name:")
			} else append(if (external) ":${name.substringAfter('/')}:" else ":$name:")
			start = match.range.last + 1
		}
		append(body.substring(start))
	}
	Text(text, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis, inlineContent = inline,
		style = if (large) LocalTextStyle.current.copy(fontSize = 44.sp, lineHeight = 54.sp) else LocalTextStyle.current)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EmojiPicker(close: () -> Unit, select: (String) -> Unit) {
	val ctx = LocalContext.current
	val scope = rememberCoroutineScope()
	val colors = MaterialTheme.colorScheme
	val prefs = remember(ctx) {
		val privateSpace = EntryPointAccessors.fromApplication(ctx.applicationContext, EmojiAdminDependencies::class.java).settings.inPrivateSpace
		ctx.getSharedPreferences(if (privateSpace) "private_emoji" else "emoji", Context.MODE_PRIVATE)
	}
	var recent by remember { mutableStateOf(prefs.getString("recent", "").orEmpty().split('|').filter(String::isNotBlank)) }
	var stars by remember { mutableStateOf(prefs.getStringSet("stars", emptySet()).orEmpty().toSet()) }
	var query by remember { mutableStateOf("") }
	val shortcuts = remember { linkedMapOf(
		"Animated" to "✨", "Favourites" to "★", "Recent" to "◷", "Blobs" to "🫠",
		"Anime & Manga" to "🎴", "Community" to "💬", "Faces" to "🙂", "Hands" to "👋",
		"Hearts" to "❤️", "Nature" to "🌿", "Food" to "🍜", "More" to "•••",
	) }
	var collapsed by remember { mutableStateOf(emptySet<String>()) }
	var full by remember { mutableStateOf(emptySet<String>()) }
	val grid = rememberLazyGridState()
	var catalog by remember { mutableStateOf(emptyList<Glyph>()) }
	var offline by remember { mutableStateOf(false) }
	var refresh by remember { mutableIntStateOf(0) }
	var installed by remember { mutableStateOf(PublicPack.entries.filter { it.installed(ctx) }) }
	var downloading by remember { mutableStateOf<PublicPack?>(null) }
	var progress by remember { mutableFloatStateOf(0f) }
	var failed by remember { mutableStateOf<PublicPack?>(null) }
	var credits by remember { mutableStateOf(false) }
	LaunchedEffect(Unit) {
		catalog = EmojiPack.standard(ctx.applicationContext) + publicCatalog(ctx.applicationContext)
	}
	LaunchedEffect(refresh) { offline = !EmojiPack.sync(ctx.applicationContext, refresh > 0) }
	val approved = EmojiPack.approved
	val all = remember(catalog, approved, installed) {
		val custom = approved.map { (name, image) ->
			val ext = if (image is File && image.extension == "gif") "gif" else "png"
			Glyph("Community", "![:$name:](emoji/$name.$ext)", image, name)
		}
		custom + catalog.filter { glyph -> PublicPack.entries.none { it.title == glyph.category && it !in installed } }
	}
	val groups = remember(all, query, recent, stars) {
		if (query.isNotBlank()) {
			mapOf("Results" to all.filter { it.name.contains(query.trim(), true) || it.value == query })
		} else {
			val grouped = all.groupBy { it.category }
			shortcuts.keys.associateWith { title ->
				when (title) {
					"Recent" -> recent.mapNotNull(all.associateBy { it.value }::get)
					"Favourites" -> all.filter { it.value in stars }
					else -> grouped[title].orEmpty()
				}
			}
		}
	}
	val sections = remember(groups, installed, collapsed, full) {
		emojiSections(groups, installed, collapsed, full)
	}
	val active by remember(sections) { derivedStateOf {
		sections.lastOrNull { it.start <= grid.firstVisibleItemIndex }?.title
	} }
	LaunchedEffect(query) { grid.scrollToItem(0) }
	ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
		Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp)) {
			TextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
				placeholder = { Text("Search all emoji") }, shape = RoundedCornerShape(24.dp),
				colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
			Row(Modifier.padding(top = 10.dp).heightIn(max = 400.dp).weight(1f, fill = false)) {
				if (query.isBlank()) Column(
					Modifier.width(48.dp).background(colors.onSurface.copy(alpha = .045f), RoundedCornerShape(22.dp))
						.verticalScroll(rememberScrollState()),
				) {
					for (section in sections) {
						val selected = active == section.title
						Box(Modifier.size(48.dp).padding(3.dp)
							.background(if (selected) colors.primary.copy(alpha = .2f) else Color.Transparent, RoundedCornerShape(16.dp))
							.semantics { contentDescription = section.title }
							.clickable {
								collapsed = collapsed - section.title
								scope.launch { grid.animateScrollToItem(section.start) }
							}, contentAlignment = Alignment.Center) {
							Text(shortcuts[section.title].orEmpty(), fontSize = 21.sp, color = if (selected) colors.primary else colors.onSurfaceVariant)
						}
					}
				}
				LazyVerticalGrid(GridCells.Adaptive(46.dp), Modifier.weight(1f).height(400.dp).padding(start = 8.dp), state = grid) {
					for (section in sections) {
						val title = section.title
						val missing = section.missing
						item(key = "header-$title", span = { GridItemSpan(maxLineSpan) }) {
							Row(Modifier.fillMaxWidth().clickable(enabled = title != "Results") {
								collapsed = if (section.closed) collapsed - title else collapsed + title
							}.padding(horizontal = 6.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
								Text(title, style = MaterialTheme.typography.titleSmall)
								if (title != "Results") Icon(painterResource(if (section.closed) R.drawable.ic_chevron_right else R.drawable.ic_expand_more),
									if (section.closed) "Expand" else "Collapse", Modifier.size(20.dp))
							}
						}
						if (section.closed) continue
						if (title == "Community") item(key = "manage", span = { GridItemSpan(maxLineSpan) }) {
							Column {
								Row(Modifier.horizontalScroll(rememberScrollState())) {
									TextButton({
										val link = Uri.parse("https://github.com/Project-DeepSync/Yugen/issues/new?template=emoji.yml")
										runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, link)) }
									}) { Text("Submit on GitHub") }
									TextButton({ refresh++ }) { Text("Refresh") }
								}
								AdminEmojiButton { refresh++ }
								if (offline) Text("Offline · Showing saved emoji", style = MaterialTheme.typography.bodySmall)
							}
						}
						if (missing != null) item(key = "download-$title", span = { GridItemSpan(maxLineSpan) }) {
							Column(Modifier.fillMaxWidth().background(colors.primary.copy(alpha = .08f), RoundedCornerShape(24.dp)).padding(20.dp),
								verticalArrangement = Arrangement.spacedBy(12.dp)) {
								Text(if (missing == PublicPack.BLOBS) "Blob Emoji" else "Maojing · Chibi reactions", style = MaterialTheme.typography.titleLarge)
								Text(if (missing == PublicPack.BLOBS) "547 emoji · Blobs.gg · Apache 2.0" else "64 reactions · 1cyberlangke1 · CC0")
								Text("Download once to use and see this pack offline. Keep the picker open while downloading.", style = MaterialTheme.typography.bodySmall)
								if (failed == missing) Text("Couldn’t verify the download. Try again.", color = colors.error)
								if (downloading == missing) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
								Button({
									downloading = missing
									progress = 0f
									failed = null
									scope.launch {
										try {
											missing.install(ctx.applicationContext) { progress = it }
											installed = installed + missing
										} catch (e: CancellationException) { throw e }
										catch (_: Exception) { failed = missing }
										finally { downloading = null }
									}
								}, enabled = downloading == null) { Text("Download · ${missing.bytes / 1_000_000} MB") }
							}
						} else if (section.items.isEmpty()) item(key = "empty-$title", span = { GridItemSpan(maxLineSpan) }) {
							Text(when {
								catalog.isEmpty() -> "Loading emoji…"
								title == "Results" -> "No matching emoji"
								title == "Favourites" -> "Hold an emoji to save it here"
								title == "Recent" -> "Recent emoji will appear here"
								else -> "No emoji available"
							}, Modifier.padding(start = 6.dp, bottom = 10.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
						}
						items(section.items, key = { "$title-${it.value}" }) { glyph ->
							val saved = glyph.value in stars
							Box(Modifier.height(48.dp).combinedClickable(
								onLongClickLabel = if (saved) "Remove from favourites" else "Add to favourites",
								onLongClick = {
									stars = if (saved) stars - glyph.value else stars + glyph.value
									prefs.edit().putStringSet("stars", stars).apply()
								},
								onClick = {
									recent = (listOf(glyph.value) + recent).distinct().take(36)
									prefs.edit().putString("recent", recent.joinToString("|")).apply()
									select(glyph.value)
								}), contentAlignment = Alignment.Center) {
								AsyncImage(glyph.image, glyph.name, Modifier.size(36.dp))
								if (saved) Text("★", Modifier.align(Alignment.TopEnd), color = colors.primary, fontSize = 12.sp)
							}
						}
						if (section.more) item(key = "more-$title", span = { GridItemSpan(maxLineSpan) }) {
							TextButton({
								if (title in full) {
									full = full - title
									scope.launch { grid.scrollToItem(section.start) }
								} else full = full + title
							}) { Text(if (title in full) "Show fewer" else "Show all ${groups[title]?.size}") }
						}
					}
				}
			}
			Row(verticalAlignment = Alignment.CenterVertically) {
				Text("Hold to favourite", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
				TextButton({ credits = true }) { Text("Credits & licenses") }
			}
		}
	}
	if (credits) EmojiCredits { credits = false }
}

@Composable
private fun EmojiCredits(close: () -> Unit) {
	val links = LocalUriHandler.current
	val ctx = LocalContext.current
	var apache by remember { mutableStateOf(false) }
	AlertDialog(onDismissRequest = close, title = { Text("Emoji credits") }, text = {
		Column(Modifier.verticalScroll(rememberScrollState())) {
			for ((label,url) in listOf(
				"Animated Noto Emoji · Google" to "https://googlefonts.github.io/noto-emoji-files/?view=docs",
				"Twemoji · Twitter and contributors" to "https://github.com/jdecked/twemoji",
				"Both licensed under CC BY 4.0" to "https://creativecommons.org/licenses/by/4.0/",
				"Blob Emoji · Blobs.gg" to "https://blobs.gg/",
				"Maojing · 1cyberlangke1 · CC0" to "https://github.com/yyh-001/dsh-meme-packs/blob/main/catalog.json",
			)) TextButton({ runCatching { links.openUri(url) } }) { Text(label) }
			TextButton({ apache = !apache }) { Text("Blob Emoji · Apache License 2.0") }
			if (apache) Text(remember { ctx.assets.open("blob-license.txt").bufferedReader().use { it.readText() } }, style = MaterialTheme.typography.bodySmall)
		}
	}, confirmButton = { TextButton(close) { Text("Done") } })
}


internal data class EmojiSection(
	val title: String,
	val start: Int,
	val items: List<Glyph>,
	val missing: PublicPack?,
	val closed: Boolean,
	val more: Boolean,
)

internal fun emojiSections(
	groups: Map<String, List<Glyph>>,
	installed: List<PublicPack>,
	collapsed: Set<String>,
	full: Set<String>,
): List<EmojiSection> {
	var start = 0
	return groups.map { (title, values) ->
		val missing = PublicPack.entries.find { it.title == title && it !in installed }
		val more = title != "Results" && values.size > 12
		val shown = if (more && title !in full) values.take(12) else values
		val section = EmojiSection(title, start, shown, missing, title in collapsed, more)
		// The rail targets grid item indices, including headers, actions and empty states.
		start++
		if (!section.closed) {
			if (title == "Community") start++
			start += if (missing != null || shown.isEmpty()) 1 else shown.size
			if (more) start++
		}
		section
	}
}
