package org.koitharu.kotatsu.tracker.ui.updates

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularLibrary
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import coil3.compose.AsyncImage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.network.BaseHttpClient
import org.koitharu.kotatsu.settings.compose.DropSauceTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject

private class Airing(val at: Long, val episode: Int, val title: String, val cover: String)

/** This week's anime episodes from AniList, one day at a time. */
@AndroidEntryPoint
class AiringFragment : Fragment() {

	@Inject
	@BaseHttpClient
	lateinit var httpClient: OkHttpClient

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) =
		ComposeView(requireContext()).apply {
			setContent { DropSauceTheme { Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Transparent) { Schedule() } } }
		}

	@Composable
	private fun Schedule() {
		val days = remember {
			List(7) { i ->
				Calendar.getInstance().apply {
					add(Calendar.DAY_OF_YEAR, i)
					set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
				}
			}
		}
		var day by remember { mutableIntStateOf(0) }
		var retry by remember { mutableIntStateOf(0) }
		var failed by remember { mutableStateOf(false) }
		var items by remember { mutableStateOf<List<Airing>?>(null) }
		LaunchedEffect(day, retry) {
			items = null
			failed = false
			try {
				val start = days[day].timeInMillis / 1000
				val end = (days[day].clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis / 1000
				items = withContext(Dispatchers.IO) { load(start, end) }
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				failed = true
			}
		}
		val dayFormat = remember { SimpleDateFormat("EEE d", Locale.getDefault()) }
		val time = android.text.format.DateFormat.getTimeFormat(requireContext())
		val colors = MaterialTheme.colorScheme
		val tile = RoundedCornerShape(if (angularLibrary) 2.dp else 20.dp)
		Column(Modifier.navigationBarsPadding().padding(top = 8.dp)) {
			LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				items(7) { i ->
					FilterChip(shape = RoundedCornerShape(if (angularLibrary) 3.dp else 22.dp),
						colors = FilterChipDefaults.filterChipColors(selectedContainerColor = colors.primary,
							selectedLabelColor = colors.onPrimary, containerColor = colors.surfaceContainer),
						selected = day == i, onClick = { day = i }, label = { Text(dayFormat.format(days[i].time)) })
				}
			}
			val list = items
			when {
				failed -> TextButton(onClick = { retry++ }, modifier = Modifier.padding(16.dp)) { Text(getString(R.string.try_again)) }
				list == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
				list.isEmpty() -> Text(getString(R.string.nothing_found), Modifier.padding(20.dp), color = colors.onSurfaceVariant)
				else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
					items(list) { a ->
						Row(
							Modifier.fillMaxWidth().clip(tile).background(colors.surfaceContainer)
								.border(1.dp, colors.onSurface.copy(alpha = .10f), tile)
								.clickable { router.openSearch(a.title) }.padding(12.dp),
							horizontalArrangement = Arrangement.spacedBy(12.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Text(time.format(Date(a.at * 1000)), color = colors.primary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(68.dp))
							AsyncImage(a.cover, null, Modifier.size(52.dp, 74.dp).clip(RoundedCornerShape(if (angularLibrary) 0.dp else 10.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentScale = ContentScale.Crop)
							Column(Modifier.weight(1f)) {
								Text(a.title, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
								Text("EP ${a.episode}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
							}
						}
					}
				}
			}
		}
	}

	private fun load(start: Long, end: Long): List<Airing> {
		val result = ArrayList<Airing>()
		var page = 1
		do {
			val query = "{Page(page:$page,perPage:50){pageInfo{hasNextPage} airingSchedules(airingAt_greater:${start - 1},airingAt_lesser:$end,sort:TIME)" +
				"{airingAt episode media{isAdult title{userPreferred} coverImage{medium}}}}}"
			val body = JSONObject().put("query", query).toString().toRequestBody("application/json".toMediaType())
			val request = Request.Builder().url("https://graphql.anilist.co").post(body).build()
			val data = httpClient.newCall(request).execute().use { response ->
				check(response.isSuccessful)
				JSONObject(response.body!!.string()).getJSONObject("data").getJSONObject("Page")
			}
			val array = data.getJSONArray("airingSchedules")
			for (i in 0 until array.length()) {
				val o = array.getJSONObject(i)
				val media = o.getJSONObject("media")
				if (media.getBoolean("isAdult")) continue
				result += Airing(o.getLong("airingAt"), o.getInt("episode"), media.getJSONObject("title").getString("userPreferred"), media.getJSONObject("coverImage").getString("medium"))
			}
		} while (data.getJSONObject("pageInfo").getBoolean("hasNextPage") && page++ < 4)
		return result
	}
}
