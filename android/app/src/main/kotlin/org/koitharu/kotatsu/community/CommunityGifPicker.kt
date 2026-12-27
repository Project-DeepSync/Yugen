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
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import org.koitharu.kotatsu.R
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val GIF_LINK = """https://media\.gifsnap\.com/gifs/[a-zA-Z0-9_-]{1,180}\.(?:gif|webp)"""
private val validLink = Regex(GIF_LINK)
private data class Gif(val url: String, val title: String, val preview: String)
private data class Page(val items: List<Gif>, val next: Int?)
private val gifClient by lazy {
	OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).retryOnConnectionFailure(false).build()
}

// Separate client so Community authorization and cookies never accompany search queries.
private suspend fun fetchGifs(query: String, page: Int): Page = suspendCancellableCoroutine { result ->
	val path = if (query.isBlank()) "trending" else "search"
	val url = "https://gifsnap.com/api/v1/gifs/$path".toHttpUrl().newBuilder()
		.apply { if (query.isNotBlank()) addQueryParameter("q", query) }
		.addQueryParameter("page", page.toString()).addQueryParameter("limit", "12").build()
	val call = gifClient.newCall(Request.Builder().url(url).build())
	result.invokeOnCancellation { call.cancel() }
	call.enqueue(object : Callback {
		override fun onFailure(call: Call, e: IOException) = result.resumeWithException(e)
		override fun onResponse(call: Call, response: Response) {
			val parsed = runCatching {
				response.use {
					check(it.isSuccessful)
					val json = JSONObject(it.body.string())
					val data = json.getJSONArray("data")
					val gifs = buildList {
						for (i in 0 until data.length()) {
							val item = data.getJSONObject(i)
							val link = item.str("url")
							if (!validLink.matches(link)) continue
							val preview = item.optJSONObject("animated_preview")?.str("url")
								?.takeIf { value -> value.startsWith("https://static.klipy.com/") }
							add(Gif(link, item.str("title").ifBlank { "GIF" }, preview ?: link))
						}
					}
					Page(gifs, json.optJSONObject("pagination")?.optInt("next_page")?.takeIf { n -> n > page })
				}
			}
			result.resumeWith(parsed)
		}
	})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunityGifPicker(close: () -> Unit, files: () -> Unit, select: (String) -> Unit) {
	val c = MaterialTheme.colorScheme
	var search by remember { mutableStateOf("") }
	val query = search.trim()
	val gifs = remember(query) { mutableStateListOf<Gif>() }
	var page by remember(query) { mutableIntStateOf(1) }
	var next by remember(query) { mutableStateOf<Int?>(null) }
	var retry by remember { mutableIntStateOf(0) }
	var loading by remember(query) { mutableStateOf(true) }
	var failed by remember(query) { mutableStateOf(false) }
	val grid = rememberLazyGridState()
	LaunchedEffect(query, page, retry) {
		loading = true
		failed = false
		if (page == 1) {
			grid.scrollToItem(0)
			if (query.isNotBlank()) delay(400)
		}
		try {
			val response = fetchGifs(query, page)
			gifs.addAll(response.items.distinctBy { it.url }.filter { gif -> gifs.none { it.url == gif.url } })
			next = response.next
		} catch (e: CancellationException) {
			throw e
		} catch (_: Exception) {
			failed = true
		}
		loading = false
	}
	ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
		containerColor = c.surfaceContainerLow) {
		val keyboard = LocalSoftwareKeyboardController.current
		Column(Modifier.fillMaxWidth().fillMaxHeight(.89f).imePadding().padding(horizontal = 16.dp)) {
			Row(verticalAlignment = Alignment.CenterVertically) {
				Text("GIFs", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
				Text("  via GifSnap", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, modifier = Modifier.weight(1f))
				TextButton(onClick = files) { Text("From device") }
				IconButton(onClick = close) { Icon(painterResource(R.drawable.ic_close), "Close GIF picker") }
			}
			TextField(search, { search = it.take(100) }, Modifier.fillMaxWidth(), singleLine = true,
				placeholder = { Text("Search GIFs") }, shape = CircleShape, colors = editorColors(c.surfaceContainerHighest),
				leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
				trailingIcon = { if (search.isNotEmpty()) IconButton(onClick = { search = "" }) {
					Icon(painterResource(R.drawable.ic_close), "Clear search")
				} },
				keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
				keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }))
			LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				items(listOf("Trending", "Anime", "Laugh", "Happy", "Shocked", "Cry", "Hug", "Love")) { category ->
					val term = if (category == "Trending") "" else category
					FilterChip(query.equals(term, true), { search = term; keyboard?.hide() }, { Text(category) }, shape = CircleShape)
				}
			}
			LazyVerticalGrid(GridCells.Adaptive(140.dp), Modifier.weight(1f), state = grid,
				horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
				contentPadding = PaddingValues(bottom = 16.dp)) {
				items(gifs, key = { it.url }) { gif ->
					var model by remember(gif) { mutableStateOf(gif.preview) }
					var broken by remember(gif) { mutableStateOf(false) }
					Box(Modifier.fillMaxWidth().aspectRatio(1.25f).clip(RoundedCornerShape(14.dp))
						.background(c.surfaceContainerHighest).clickable {
							if (broken) broken = false else select(gif.url)
						}, contentAlignment = Alignment.Center) {
						if (broken) Text("Retry preview") else AsyncImage(model, gif.title, Modifier.fillMaxSize(),
							contentScale = ContentScale.Fit, onError = {
								if (model != gif.url) model = gif.url else broken = true
							})
					}
				}
				item(span = { GridItemSpan(maxLineSpan) }) {
					Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
						when {
							loading -> CircularProgressIndicator(Modifier.size(28.dp))
							failed -> {
								Text("Couldn’t load GIFs. Check your connection.")
								TextButton(onClick = { retry++ }) { Text("Try again") }
							}
							gifs.isEmpty() -> Text("No GIFs found. Try another search.")
							next != null -> FilledTonalButton(onClick = { next?.let { page = it } }) { Text("Load more") }
						}
					}
				}
			}
		}
	}
}
