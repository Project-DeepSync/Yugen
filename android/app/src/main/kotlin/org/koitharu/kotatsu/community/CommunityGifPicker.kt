package org.koitharu.kotatsu.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import org.koitharu.kotatsu.R
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

import org.koitharu.kotatsu.BuildConfig
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color

internal const val LEGACY_GIF = """https://media\.gifsnap\.com/gifs/[a-zA-Z0-9_-]{1,180}\.(?:gif|webp)"""
internal const val KLIPY_MEDIA = """https://static\.klipy\.com/ii/(?:[a-zA-Z0-9_-]{1,128}/){1,6}[a-zA-Z0-9_-]{1,180}\.(?:gif|webp)"""
internal const val GIF_LINK = "(?:$LEGACY_GIF|$KLIPY_MEDIA)"
internal data class Gif(val url: String, val title: String, val preview: String, val credit: String = "")
private data class Page(val items: List<Gif>, val next: Int?)
private val gifClient by lazy {
	OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).followRedirects(false).retryOnConnectionFailure(false).build()
}

private fun parsePage(json: JSONObject, plugin: JSONObject?, page: Int, stickers: Boolean): Page {
	if (plugin != null) {
		val data = json.getJSONArray(plugin.str("results"))
		val items = (0 until data.length()).mapNotNull { index ->
			val item = data.optJSONObject(index) ?: return@mapNotNull null
			val url = item.str(plugin.str("media"))
			if (Regex(LEGACY_GIF).matches(url)) Gif(url, item.str(plugin.str("title")), url) else null
		}
		return Page(items, json.optJSONObject(plugin.str("pagination"))?.optInt(plugin.str("next"))?.takeIf { it > page })
	}
	val payload = json.getJSONObject("data")
	val data = payload.getJSONArray("data")
	val items = (0 until data.length()).mapNotNull { index ->
		val item = data.optJSONObject(index) ?: return@mapNotNull null
		val file = item.optJSONObject("file") ?: return@mapNotNull null
		fun link(size: String) = file.optJSONObject(size)?.optJSONObject("gif")?.str("url")?.takeIf { Regex(KLIPY_MEDIA).matches(it) }
		val url = link("hd") ?: link("md") ?: link("sm") ?: return@mapNotNull null
		val by = listOf("username", "creator", "source").map { item.str(it).replace(Regex("\\s+"), " ").trim().take(100) }
			.filter { it.isNotBlank() }.distinct().joinToString(" · ")
		val credit = if (stickers) "KLIPY sticker" else "KLIPY GIF"
		Gif(url, item.str("title"), link("sm") ?: link("md") ?: url, if (by.isBlank()) credit else "$credit · $by")
	}
	return Page(items, if (payload.optBoolean("has_next") && items.isNotEmpty()) page + 1 else null)
}

private suspend fun fetchGifs(query: String, page: Int, stickers: Boolean, plugin: JSONObject?): Page = suspendCancellableCoroutine { result ->
	val kind = if (stickers) "stickers" else "gifs"
	val path = if (query.isBlank()) "trending" else "search"
	val base = if (plugin == null) "https://api.klipy.com/api/v1/"+BuildConfig.KLIPY_API_KEY+"/$kind/$path"
		else plugin.str("endpoint") + plugin.str(if (query.isBlank()) "popular" else "search")
	val url = base.toHttpUrl().newBuilder().apply {
		if (query.isNotBlank()) addQueryParameter(plugin?.str("query") ?: "q", query)
		addQueryParameter("page", page.toString())
		addQueryParameter(plugin?.str("limit") ?: "per_page", "12")
		if (plugin == null) addQueryParameter("content_filter", "high")
	}.build()
	val call = gifClient.newCall(Request.Builder().url(url).build())
	result.invokeOnCancellation { call.cancel() }
	call.enqueue(object : Callback {
		override fun onFailure(call: Call, e: IOException) = result.resumeWithException(IOException("Connection failed"))
		override fun onResponse(call: Call, response: Response) {
			result.resumeWith(runCatching {
				response.use {
					if (it.code == 429) throw IOException("Search limit reached. Try again later.")
					if (!it.isSuccessful) throw IOException("Provider unavailable")
					parsePage(JSONObject(it.body.string()), plugin, page, stickers)
				}
			})
		}
	})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunityGifPicker(close: () -> Unit, files: () -> Unit, select: (Gif) -> Unit, initialStickers: Boolean = false) {
	val c = MaterialTheme.colorScheme
	var search by remember { mutableStateOf("") }
	val context = LocalContext.current
	val installed = remember { context.selectedGifPlugin() }
	var stickers by remember { mutableStateOf(initialStickers) }
	val plugin = if (stickers) null else installed
	val provider = plugin?.str("name") ?: "KLIPY"
	val query = search.trim()
	val kind = if (stickers) "stickers" else "GIFs"
	val configured = plugin != null || BuildConfig.KLIPY_API_KEY.isNotBlank()
	val gifs = remember(query, stickers) { mutableStateListOf<Gif>() }
	var page by remember(query, stickers) { mutableIntStateOf(1) }
	var next by remember(query, stickers) { mutableStateOf<Int?>(null) }
	var retry by remember { mutableIntStateOf(0) }
	var loading by remember(query, stickers) { mutableStateOf(true) }
	var failed by remember(query, stickers) { mutableStateOf("") }
	val grid = rememberLazyGridState()
	val seen = remember(query, stickers) { hashSetOf<String>() }
	LaunchedEffect(query, stickers, next, loading, failed) {
		val upcoming = next ?: return@LaunchedEffect
		if (loading || failed.isNotEmpty() || upcoming <= page) return@LaunchedEffect
		snapshotFlow {
			val layout = grid.layoutInfo
			layout.totalItemsCount >= gifs.size &&
				(layout.visibleItemsInfo.lastOrNull()?.index ?: -1) >= (gifs.size - 6).coerceAtLeast(0)
		}.first { it }
		page = upcoming
	}
	LaunchedEffect(query, stickers, page, retry) {
		if (!configured) { loading = false; return@LaunchedEffect }
		loading = true
		failed = ""
		if (page == 1) {
			grid.scrollToItem(0)
			if (query.isNotBlank()) delay(400)
		}
		try {
			val response = fetchGifs(query, page, stickers, plugin)
			val fresh = response.items.filter { seen.add(it.url) }
			gifs.addAll(fresh)
			// Stop a provider repeating its final page from creating a request loop.
			next = response.next?.takeIf { fresh.isNotEmpty() && it > page }
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			failed = if (e.message?.startsWith("Search limit") == true) "Search limit reached. Try later." else "Couldn’t load $kind from $provider."
		}
		loading = false
	}
	ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
		containerColor = c.surfaceContainerLow) {
		val keyboard = LocalSoftwareKeyboardController.current
		Column(Modifier.fillMaxWidth().fillMaxHeight(.89f).imePadding().padding(horizontal = 16.dp)) {
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
				for (isSticker in listOf(false, true)) {
					val active = stickers == isSticker
					Surface(onClick = {
						if (installed != null && stickers != isSticker) search = ""
						stickers = isSticker
						keyboard?.hide()
					}, shape = CircleShape,
						color = if (active) c.primaryContainer else Color.Transparent,
						contentColor = if (active) c.onPrimaryContainer else c.onSurfaceVariant) {
						Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
							if (isSticker) Icon(painterResource(R.drawable.ic_yugen_sticker), null, Modifier.size(20.dp).padding(end = 3.dp))
							Text(if (isSticker) "Stickers" else "GIFs", style = MaterialTheme.typography.titleSmall)
						}
					}
				}
				Spacer(Modifier.weight(1f))
				IconButton(onClick = files) { Icon(painterResource(R.drawable.ic_images), "GIF from device") }
				IconButton(onClick = close) { Icon(painterResource(R.drawable.ic_close), "Close") }
			}
			Text("Powered by $provider", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant,
				modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 10.dp))
			TextField(search, { search = it.take(100) }, Modifier.fillMaxWidth(), singleLine = true,
				placeholder = { Text("Search $provider") }, shape = CircleShape, colors = editorColors(c.surfaceContainerHighest),
				leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
				trailingIcon = { if (search.isNotEmpty()) IconButton(onClick = { search = "" }) {
					Icon(painterResource(R.drawable.ic_close), "Clear search")
				} },
				keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
				keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }))
			LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				items(listOf("Trending", "Anime", "Laugh", "Happy", "Shocked", "Cry", "Hug", "Love")) { category ->
					val term = if (category == "Trending") "" else category
					TextButton({ search = term; keyboard?.hide() }, contentPadding = PaddingValues(horizontal = 6.dp)) {
						Text(category, color = if (query.equals(term, true)) c.primary else c.onSurfaceVariant)
					}
				}
			}
			LazyVerticalGrid(GridCells.Adaptive(if (stickers) 96.dp else 145.dp), Modifier.weight(1f), state = grid,
				horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
				contentPadding = PaddingValues(bottom = 16.dp)) {
				items(gifs, key = { it.url }) { gif ->
					var model by remember(gif) { mutableStateOf(gif.preview) }
					var broken by remember(gif) { mutableStateOf(false) }
					Box(Modifier.fillMaxWidth().aspectRatio(if (stickers) 1f else 1.12f).clip(RoundedCornerShape(14.dp))
						.background(if (stickers) Color.Transparent else c.surfaceContainerHighest).clickable {
							if (broken) broken = false else select(gif)
						}, contentAlignment = Alignment.Center) {
						if (broken) Text("Retry preview") else AsyncImage(remember(model) { communityModel(context, model) }, gif.title, Modifier.fillMaxSize(),
							contentScale = if (stickers) ContentScale.Fit else ContentScale.Crop, onError = {
								if (model != gif.url) model = gif.url else broken = true
							})
						if (" · " in gif.credit) Text(gif.credit.substringAfter(" · "), color = Color.White,
							style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.BottomStart)
								.background(Color.Black.copy(alpha = .72f)).padding(4.dp))
					}
				}
				item(span = { GridItemSpan(maxLineSpan) }) {
					Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
						when {
							loading -> CircularProgressIndicator(Modifier.size(28.dp))
							!configured -> Text("KLIPY isn’t configured in this build.")
							failed.isNotEmpty() -> {
								Text(failed)
								TextButton(onClick = { retry++ }) { Text("Try again") }
							}
							gifs.isEmpty() -> Text("No $kind found. Try another search.")
						}
					}
				}
			}
		}
	}
}
