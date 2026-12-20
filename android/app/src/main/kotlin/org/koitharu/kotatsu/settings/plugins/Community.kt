package org.koitharu.kotatsu.settings.plugins

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import org.json.JSONArray
import org.koitharu.kotatsu.core.prefs.*
import org.koitharu.kotatsu.settings.compose.SettingsScaffold
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private data class Listing(val name: String, val caption: String, val color: Color, val raw: String,
	val pack: StylePlugin?, val glyphs: List<List<String>>, val motion: Components.Motion?) {
	val category get() = when { pack != null -> "Interface"; motion != null -> "Animation"; else -> "Icons" }
}

private fun parseCatalog(text: String): List<Listing> {
	val array = JSONArray(text)
	require(array.length() in 1..100)
	return List(array.length()) { i ->
		val entry = array.getJSONObject(i)
		val p = entry.getJSONObject("plugin")
		require(p.getInt("version") == 1)
		val raw = p.toString()
		val kind = p.optString("type", "ui")
		require(kind in listOf("ui", "icons", "motion"))
		val pack = if (kind == "ui") StylePlugin.parse(raw) else null
		val glyphs = if (kind == "icons") {
			val map = p.getJSONObject("glyphs")
			require(map.length() in 1..NavItem.entries.size)
			map.keys().asSequence().map { key ->
				NavItem.valueOf(key)
				val rows = map.getJSONArray(key)
				val size = rows.length()
				require(size in 8..32)
				List(size) { rows.getString(it).also { line -> require(line.length == size && line.all { c -> c == '#' || c == '.' }) } }
			}.toList()
		} else emptyList()
		val motion = if (kind == "motion") Components.Motion(p.getLong("durationMs"), p.getDouble("scale").toFloat(),
			p.getDouble("alpha").toFloat(), p.optDouble("rotation", 0.0).toFloat()).also {
			require(it.duration in 60..800 && it.scale in .5f..1f && it.alpha in 0f..1f && it.rotation in -12f..12f)
		} else null
		Listing(pack?.name ?: entry.getString("name").take(40), entry.getString("description").take(120),
			Color(android.graphics.Color.parseColor(entry.getString("color"))), raw, pack, glyphs, motion)
	}
}

private fun fetchCatalog(): String {
	val conn = URL("https://project-deepsync.github.io/android-plugins/catalog.json").openConnection() as HttpURLConnection
	try {
		conn.connectTimeout = 6000
		conn.readTimeout = 8000
		conn.instanceFollowRedirects = false
		require(conn.responseCode == 200)
		val text = conn.inputStream.bufferedReader().use { reader ->
			buildString {
				val buffer = CharArray(4096)
				while (true) {
					val n = reader.read(buffer)
					if (n < 0) break
					require(length + n <= 262144)
					append(buffer, 0, n)
				}
			}
		}
		return text
	} finally { conn.disconnect() }
}

@Composable
private fun Listing.Art(performance: Boolean) {
	val style = pack
	when {
		style != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
			Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
				repeat(if (style.grounded) 2 else 3) { i ->
					Spacer(Modifier.weight(if (i == 0) 2f else 1f).height(62.dp).background(
						Brush.linearGradient(listOf(color.copy(1f - i * .2f), Color(0xff212037))),
						RoundedCornerShape((style.radius / 2).dp)))
				}
			}
			Surface(modifier = Modifier.fillMaxWidth(if (style.grounded) 1f else .84f).align(androidx.compose.ui.Alignment.CenterHorizontally),
				color = lerp(Color(0xff11121c), color, style.tint), contentColor = Color.White,
				shape = RoundedCornerShape(if (style.grounded) 0.dp else 24.dp)) {
				Box(Modifier.padding(vertical = 6.dp)) { IconStrip(style.icons) }
			}
		}
		motion != null -> MotionSample(ListAnimStyle.FADE, !performance, motion)
		else -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
			val ink = lerp(MaterialTheme.colorScheme.onSurface, color, .45f)
			glyphs.take(4).forEach { rows ->
				Canvas(Modifier.size(34.dp)) {
					val step = size.width / rows.size
					rows.forEachIndexed { y, row -> row.forEachIndexed { x, c ->
						if (c == '#') drawRect(ink, Offset(x * step, y * step), Size(step, step))
					} }
				}
			}
		}
	}
}

@Composable
internal fun Community(settings: AppSettings, back: () -> Unit, apply: () -> Unit) {
	BackHandler(onBack = back)
	val ctx = LocalContext.current
	val scope = rememberCoroutineScope()
	val cs = MaterialTheme.colorScheme
	var listings by remember { mutableStateOf(emptyList<Listing>()) }
	var filter by remember { mutableStateOf("All") }
	var detail by remember { mutableStateOf<Listing?>(null) }
	var retry by remember { mutableIntStateOf(0) }
	var loading by remember { mutableStateOf(true) }
	var offline by remember { mutableStateOf(false) }
	var busy by remember { mutableStateOf(false) }
	var failed by remember { mutableStateOf(false) }
	LaunchedEffect(retry) {
		offline = false
		loading = true
		val cache = File(ctx.cacheDir, "plugin-catalog-v1.json")
		try {
			if (listings.isEmpty()) listings = withContext(Dispatchers.IO) {
				runCatching { require(cache.length() <= 1048576); parseCatalog(cache.readText()) }.getOrDefault(emptyList())
			}
			listings = withContext(Dispatchers.IO) {
				val raw = fetchCatalog()
				val parsed = parseCatalog(raw)
				runCatching {
					val temp = File.createTempFile("catalog", ".tmp", ctx.cacheDir)
					try { temp.writeText(raw); check(temp.renameTo(cache)) } finally { temp.delete() }
				}
				parsed
			}
			if (listings.none { it.category == filter }) filter = "All"
		}
		catch (e: CancellationException) { throw e }
		catch (_: Exception) { offline = true }
		finally { loading = false }
	}
	SettingsScaffold {
		item {
			Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
				Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
					Text("Community", modifier = Modifier.weight(1f), color = cs.onSurface, style = MaterialTheme.typography.titleLarge)
					TextButton(onClick = back) { Text("My plugins") }
				}
				Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
					(listOf("All") + listings.map { it.category }.distinct()).forEach { label ->
						FilterChip(selected = filter == label, onClick = { filter = label }, label = { Text(label) })
					}
				}
				if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
				if (offline) TextButton(onClick = { retry++ }) { Text(if (listings.isEmpty()) "Catalog unavailable · Retry" else "Showing saved catalog · Retry") }
			}
		}
		listings.filter { filter == "All" || filter == it.category }.forEach { entry ->
			item {
				val installed = entry.pack?.let { p -> settings.stylePlugins.any { it.id == p.id } } == true
				PreviewCard(entry.name, entry.category + " · " + entry.caption, false, { failed = false; detail = entry },
					if (installed) "Installed" else "View") { entry.Art(settings.isPerformanceMode) }
			}
		}
	}
	detail?.let { entry ->
		val pack = entry.pack
		var useTabs by remember(entry) { mutableStateOf(pack?.let { settings.navigationEnabled(it) } ?: false) }
		val replace = when {
			pack != null -> settings.stylePlugins.any { it.id == pack.id }
			entry.motion != null -> Components.motion != null
			else -> Components.icons.isNotEmpty()
		}
		AlertDialog(onDismissRequest = { if (!busy) detail = null },
			shape = RoundedCornerShape(UiPackRuntime.radius.dp),
			title = { Text(entry.name) },
			text = {
				Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
					entry.Art(settings.isPerformanceMode)
					Text(entry.caption)
					Text(if (pack != null) "Applies the " + pack.geometry.name + " layout and its plugin settings."
						else "Overrides the current " + entry.category.lowercase() + " slot for every UI. Remove it in System.")
					pack?.navigationOption?.let { option ->
						Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
							Column(Modifier.weight(1f)) {
								Text(option.label, style = MaterialTheme.typography.titleMedium)
								Text(option.description, style = MaterialTheme.typography.bodySmall)
							}
							Switch(checked = useTabs, onCheckedChange = { useTabs = it })
						}
					}
					if (failed) Text("Install failed. Check the plugin format and available slots.", color = cs.error)
				}
			},
			confirmButton = { Button(enabled = !busy, onClick = {
				busy = true
				scope.launch {
					try {
						if (pack != null) {
							val installed = settings.installStyle(entry.raw)
							if (installed.navigationOption != null) settings.setNavigationEnabled(installed, useTabs)
							settings.selectStyle(installed)
						}
						else withContext(Dispatchers.IO) {
							val file = File.createTempFile("community", ".json", ctx.cacheDir)
							try {
								file.writeText(entry.raw)
								Components.install(ctx, if (entry.motion != null) "motion" else "icons",
									FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file))
							} finally { file.delete() }
						}
						detail = null
						back()
						apply()
					} catch (e: CancellationException) { throw e }
					catch (_: Exception) { failed = true }
					finally { busy = false }
				}
			}) { Text(if (replace) "Replace and apply" else "Install and apply") } },
			dismissButton = { TextButton(enabled = !busy, onClick = { detail = null }) { Text("Cancel") } })
	}
}
