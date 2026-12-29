package org.koitharu.kotatsu.scrobbling.common.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import org.koitharu.kotatsu.explore.ui.meta.FeedRow
import org.koitharu.kotatsu.explore.ui.meta.PickerRow
import org.koitharu.kotatsu.explore.ui.meta.MenuHeader
import org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularLibrary
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.koitharu.kotatsu.scrobbling.common.domain.model.shortName
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.home.ui.model.HomeMode
import org.koitharu.kotatsu.main.ui.nav.rememberAnyDrawablePainter
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import org.koitharu.kotatsu.scrobbling.common.domain.model.TrackerReadingEntry

private val sorts = listOf("Recently updated", "Title", "Rating", "Progress")
private val layouts = listOf("3-Col Grid", "2-Col Grid", "List")
private val HomeMode.label get() = name.lowercase().replaceFirstChar { it.uppercase() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackerLibraryScreen(
	result: Result<LibraryPage>?, service: ScrobblerService?, mode: HomeMode, tv: Boolean, movies: Boolean,
	gradient: Boolean, showResume: Boolean, syncing: Boolean, setResume: (Boolean) -> Unit,
	onMovies: (Boolean) -> Unit, onMode: (HomeMode) -> Unit, retry: () -> Unit, close: () -> Unit,
	open: (LibraryTitle, Boolean) -> Unit,
	export: (String, List<LibraryTitle>, List<LibraryTitle>) -> Unit, sync: () -> Unit,
) {
	val c = MaterialTheme.colorScheme
	val page = result?.getOrNull()
	val visual = mode == HomeMode.ANIME
	val name = stringResource(when {
		tv && movies -> R.string.tracker_movies_list
		tv -> R.string.tracker_shows_list
		visual -> R.string.tracker_anime_list
		mode == HomeMode.NOVEL -> R.string.tracker_novel_list
		else -> R.string.tracker_manga_list
	})
	var chosen by rememberSaveable(mode, movies) { mutableStateOf<ScrobblerService?>(null) }
	val tracker = service ?: chosen?.takeIf { it in page?.trackers.orEmpty() }
	val subtitle = stringResource(tracker?.titleResId ?: R.string.ds_sync_filter_all)
	var query by rememberSaveable(mode, movies) { mutableStateOf("") }
	var search by rememberSaveable(mode, movies) { mutableStateOf(false) }
	var sort by rememberSaveable { mutableIntStateOf(0) }
	var layout by rememberSaveable { mutableIntStateOf(0) }
	var reversed by rememberSaveable { mutableStateOf(false) }
	var genre by rememberSaveable(mode, movies, tracker) { mutableStateOf<String?>(null) }
	var menu by remember { mutableStateOf(false) }
	var genres by remember { mutableStateOf(false) }
	var accounts by remember { mutableStateOf(false) }
	val rows = remember(page, tracker) {
		page?.titles.orEmpty().mapNotNull { row ->
			if (tracker == null || service != null) row else {
				val entry = row.group.firstOrNull { it.service == tracker } ?: return@mapNotNull null
				row.copy(entry = entry.copy(
					rating = entry.rating ?: row.entry.rating,
					releaseStatus = entry.releaseStatus ?: row.entry.releaseStatus,
				), group = listOf(entry), summary = null)
			}
		}
	}
	val tabs = linkedMapOf(
		"READING" to if (visual) "Watching" else stringResource(R.string.ds_status_reading),
		"COMPLETED" to stringResource(R.string.ds_status_completed),
		"PLANNING" to stringResource(R.string.ds_status_planning),
		"PAUSED" to stringResource(R.string.ds_status_paused),
		"DROPPED" to stringResource(R.string.ds_status_dropped),
	)
	if (service == null && (page?.trackers?.size ?: 0) > 1) tabs["SYNC"] = stringResource(R.string.ds_sync_out_of_sync)
	var selection by rememberSaveable(mode, movies, tracker) { mutableStateOf<String?>(null) }
	val status = selection?.takeIf { it in tabs } ?: remember(rows) { tabs.keys.firstOrNull { key -> rows.any { it.entry.status == key } } ?: "READING" }
	val filtered = remember(rows, genre, query) {
		val q = query.trim()
		rows.filter { row ->
			val e = row.entry
			(genre == null || genre in e.terms) && (q.isBlank() || e.title.contains(q, true) ||
				e.altTitles.any { it.contains(q, true) } || e.terms.any { it.contains(q, true) })
		}
	}
	val counts = remember(filtered) { filtered.groupingBy { it.entry.status }.eachCount() + ("SYNC" to filtered.count { it.behind }) }
	val shown = remember(filtered, status, sort) {
		val pool = filtered.filter { if (status == "SYNC") it.behind else it.entry.status == status }
		when (sort) {
			1 -> pool.sortedBy { it.entry.title.lowercase() }
			2 -> pool.sortedByDescending { it.entry.rating ?: -1f }
			3 -> pool.sortedByDescending { it.entry.chapter }
			else -> pool.sortedByDescending { it.entry.updatedAt }
		}
	}
	val resume = remember(rows) {
		rows.asSequence().filter { it.entry.status == "READING" && it.entry.chapter > 0 &&
			(it.entry.totalChapters <= 0 || it.entry.chapter < it.entry.totalChapters) }
			.maxByOrNull { it.entry.updatedAt }
	}?.takeIf { showResume && !search }
	val grid = rememberLazyGridState()
	val strip = rememberLazyListState()
	val keys = if (reversed) tabs.keys.reversed() else tabs.keys.toList()
	LaunchedEffect(status, reversed) { strip.animateScrollToItem(keys.indexOf(status).coerceAtLeast(0)) }
	LaunchedEffect(status, query, sort, genre, tracker, mode, movies) { grid.scrollToItem(0) }
	fun stopSearch() { query = ""; search = false }
	BackHandler(search) { stopSearch() }
	if (menu) {
		val canSync = service == null && (page?.trackers?.size ?: 0) > 1
		val options = if (canSync) 6 else 5
		val icons = listOf(R.drawable.ic_sort_by_date, R.drawable.ic_sort_by_name, R.drawable.ic_star_rate, R.drawable.ic_sort_asc)
		val hints = listOf("Latest activity first", "Alphabetical order", "Highest rated first", "Furthest along first")
		ModalBottomSheet(
			onDismissRequest = { menu = false },
			sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
			shape = if (angularLibrary) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
			containerColor = c.surface, contentColor = c.onSurface,
		) {
			LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
				item {
					Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
						modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
					MenuHeader("Sort by")
				}
				items(sorts.size) { i ->
					PickerRow(i, sorts.size) {
						FeedRow(icons[i], sorts[i], hints[i], sort == i) { sort = i; menu = false }
					}
				}
				item { MenuHeader("Library") }
				item { PickerRow(0, options) {
					FeedRow(R.drawable.ic_history, "Show Resume in lists", "Continue from the bottom of your list", showResume) {
						setResume(!showResume)
					}
				} }
				item { PickerRow(1, options) {
					FeedRow(R.drawable.ic_filter_funnel, "Filter genres", genre ?: "All genres", genre != null,
						enabled = rows.any { it.entry.terms.isNotEmpty() }) { menu = false; genres = true }
				} }
				item { PickerRow(2, options) {
					FeedRow(R.drawable.ic_swap, "Reverse tabs", "Flip the order of status tabs", reversed) { reversed = !reversed }
				} }
				item { PickerRow(3, options) {
					FeedRow(R.drawable.ic_dice, "Random", "Pick a title from this tab", false, shown.isNotEmpty()) {
						menu = false
						shown.randomOrNull()?.let { open(it, false) }
					}
				} }
				item { PickerRow(4, options) {
					FeedRow(R.drawable.ic_sync_alt, "Import / export", "Transfer your tracker lists", false, rows.isNotEmpty() && !syncing) {
						menu = false
						export(subtitle, rows, shown)
					}
				} }
				if (canSync) item { PickerRow(5, options) {
					FeedRow(R.drawable.ic_sync, "Sync trackers", "Update progress across services", false, !syncing) { menu = false; sync() }
				} }
			}
		}
	}
	val backdrop = if (gradient) Modifier.background(Brush.verticalGradient(listOf(c.primary.copy(.105f), Color.Transparent), endY = 800f)) else Modifier
	Column(Modifier.fillMaxSize().background(c.background).then(backdrop).safeDrawingPadding().imePadding()) {
		Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
			if (search) {
				val focus = remember { FocusRequester() }
				OutlinedTextField(query, { query = it }, Modifier.weight(1f).focusRequester(focus),
					singleLine = true, shape = RoundedCornerShape(18.dp),
					placeholder = { Text(stringResource(R.string.ds_library_search, subtitle), maxLines = 1) })
				LaunchedEffect(Unit) { focus.requestFocus() }
				TextButton(::stopSearch) { Text(stringResource(R.string.close)) }
			} else {
				LibraryButton(R.drawable.ic_arrow_back, stringResource(R.string.close), close)
				Box(Modifier.weight(1f)) {
					Column(Modifier.fillMaxWidth().clickable(enabled = (service == null || tv) && !syncing) { accounts = true }.padding(horizontal = 6.dp)) {
						Text(name, color = c.onBackground, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
						Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
							val unit = when {
								tv && movies -> "Movies"
								tv -> "Shows"
								mode == HomeMode.NOVEL -> "Novels"
								else -> mode.label
							}
							Text(if (page == null) "—" else "${rows.size} $unit", color = c.onSurfaceVariant, fontSize = 12.sp)
							page?.trackers?.forEach { source ->
								val online = source !in page.offline
								val label = stringResource(source.titleResId)
								val ink = when {
									!online -> c.error
									c.background.luminance() < .45f -> Color(0xFF4ADE95)
									else -> Color(0xFF007442)
								}
								Spacer(Modifier.width(8.dp))
								Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier
									.clickable { if (!online) retry() else if (page.trackers.size > 1) chosen = if (chosen == source) null else source }
									.semantics { contentDescription = label; selected = chosen == source; stateDescription = if (online) "Online" else "Unavailable" }) {
									Text(if (page.trackers.size > 1) source.shortName else label,
										fontSize = 12.sp, color = ink,
										fontWeight = if (chosen == source) FontWeight.Bold else FontWeight.Medium,
										textDecoration = if (chosen == source) androidx.compose.ui.text.style.TextDecoration.Underline else null)
								}
							}
						}
					}
					DropdownMenu(accounts, { accounts = false }) {
						if (tv) {
							DropdownMenuItem({ Text(stringResource(R.string.tracker_shows_list)) }, { accounts = false; onMovies(false) })
							DropdownMenuItem({ Text(stringResource(R.string.tracker_movies_list)) }, { accounts = false; onMovies(true) })
						} else {
							HomeMode.values().forEach { target ->
								DropdownMenuItem({ Text(target.label + " List") }, { accounts = false; onMode(target) })
							}
						}
					}
				}
				LibraryButton(R.drawable.ic_search, stringResource(R.string.search)) { search = true }
				LibraryButton(if (layout == 1) R.drawable.ic_list else R.drawable.ic_grid, "Change layout") { layout = (layout + 1) % 3 }
				LibraryButton(R.drawable.ic_more_vert, "Library options") { menu = true }
			}
		}
		LazyRow(state = strip, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			items(keys) { key ->
				val active = status == key
				val bg by animateColorAsState(if (active) c.primary else c.onSurface.copy(.065f), label = "Status")
				val ink = if (active) c.onPrimary else c.onSurfaceVariant
				Row(Modifier.clip(CircleShape).background(bg).border(1.dp, c.onSurface.copy(.08f), CircleShape).clickable { selection = key }
					.semantics { selected = active }.padding(horizontal = 13.dp, vertical = 7.dp),
					verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
					Text(tabs.getValue(key).uppercase(), color = ink, fontSize = 11.sp, letterSpacing = .35.sp, fontWeight = FontWeight.SemiBold)
					Text((counts[key] ?: 0).toString(), Modifier.background(ink.copy(.1f), CircleShape).padding(horizontal = 6.dp),
						color = ink, fontSize = 11.sp, fontWeight = FontWeight.Bold)
				}
			}
		}
		Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
			val caption = when {
				genre != null -> genre.orEmpty()
				sort != 0 -> sorts[sort]
				status != "READING" -> tabs.getValue(status)
				visual -> "Currently airing & active"
				else -> "Currently reading"
			}
			Text(caption.uppercase(), Modifier.weight(1f), fontSize = 11.sp, letterSpacing = 1.sp,
				color = c.onSurfaceVariant.copy(.78f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
			Text(layouts[layout], Modifier.clickable { layout = (layout + 1) % 3 }.padding(vertical = 10.dp), color = c.onSurfaceVariant, fontSize = 11.sp)
		}
		if (genres) AlertDialog(onDismissRequest = { genres = false }, confirmButton = {}, title = { Text("Filter genres") }, text = {
			androidx.compose.foundation.lazy.LazyColumn {
				items(listOf("All genres") + rows.flatMap { it.entry.terms }.distinct().sorted()) { label ->
					Text(label, Modifier.fillMaxWidth().clickable { genre = label.takeUnless { it == "All genres" }; genres = false }.padding(12.dp))
				}
			}
		})
		page?.offline?.forEach {
			Text(stringResource(R.string.ds_sync_unreachable, stringResource(it.titleResId)), Modifier.clickable { retry() }.padding(horizontal = 14.dp), color = c.error)
		}
		if (syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
		Box(Modifier.fillMaxSize()) {
			when {
				result == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
				shown.isEmpty() -> Column(Modifier.align(Alignment.Center).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
					Text(when {
						page == null -> "Couldn’t load $subtitle"
						query.isNotBlank() -> "No matches in ${tabs[status]}"
						else -> "Nothing in ${tabs[status]} yet"
					}, color = c.onSurfaceVariant)
					if (page == null || rows.isEmpty()) TextButton(retry) { Text(stringResource(R.string.retry)) }
				}
				else -> LazyVerticalGrid(GridCells.Fixed(3 - layout), state = grid,
					modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp).clip(
						RoundedCornerShape(topStart = dimensionResource(R.dimen.cover_corner_large),
							topEnd = dimensionResource(R.dimen.cover_corner_large)),
					),
					contentPadding = PaddingValues(bottom = if (resume == null) 20.dp else 100.dp),
					horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
					items(shown) { row -> LibraryCardView(row, layout) { open(row, false) } }
				}
			}
			if (resume != null) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
				.background(Brush.verticalGradient(listOf(Color.Transparent, c.background))).padding(12.dp)) {
				ResumeTitle(resume.entry) { open(resume, true) }
			}
		}
	}
}

@Composable
private fun LibraryButton(icon: Int, label: String, click: () -> Unit) {
	val c = MaterialTheme.colorScheme
	IconButton(click, Modifier.size(46.dp)) {
		Box(Modifier.size(40.dp).background(c.onSurface.copy(.06f), CircleShape)
			.border(1.dp, c.onSurface.copy(.1f), CircleShape), contentAlignment = Alignment.Center) {
			Icon(rememberAnyDrawablePainter(icon), label, Modifier.size(19.dp), tint = c.onSurface)
		}
	}
}

private val TrackerReadingEntry.ongoing: Boolean
	get() = when (releaseStatus?.uppercase()) {
		"RELEASING", "ONGOING", "CURRENTLY_PUBLISHING", "CURRENTLY_AIRING",
		"AIRING", "RETURNING SERIES", "CONTINUING" -> true
		null, "", "UNKNOWN" -> totalChapters <= 0 && status != "COMPLETED" && !format.equals("MOVIE", true)
		else -> false
	}

private val TrackerReadingEntry.progressText: String
	@Composable
	get() = when {
		format == "MOVIE" && totalChapters == 1 -> if (chapter > 0) "Watched" else "Movie"
		isAnime -> "Ep. $chapter"
		else -> "Ch. $chapter"
	} + (if (totalChapters > 0 && !format.equals("MOVIE", true)) " / $totalChapters" else "") +
		if (ongoing) " · " + stringResource(R.string.state_ongoing) else ""

@Composable
private fun ProgressLine(entry: TrackerReadingEntry, color: Color, track: Color) {
	val fraction = when {
		entry.status == "COMPLETED" -> 1f
		entry.totalChapters > 0 -> (entry.chapter.toFloat() / entry.totalChapters).coerceIn(0f, 1f)
		else -> return
	}
	Canvas(Modifier.fillMaxWidth().height(3.dp).semantics {
		progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
	}) {
		val radius = size.height / 2
		val corner = androidx.compose.ui.geometry.CornerRadius(radius)
		drawRoundRect(track, cornerRadius = corner)
		if (fraction > 0f) {
			val width = (size.width * fraction).coerceAtLeast(size.height).coerceAtMost(size.width)
			drawRoundRect(color, size = androidx.compose.ui.geometry.Size(width, size.height), cornerRadius = corner)
		}
	}
}

@Composable
private fun Score(entry: TrackerReadingEntry, modifier: Modifier = Modifier) {
	val score = entry.rating?.takeIf { it > 0f && it <= 10f }
	Row(modifier.background(Color.Black.copy(.68f), CircleShape).padding(horizontal = 6.dp, vertical = 3.dp),
		verticalAlignment = Alignment.CenterVertically) {
		Text("★ ", color = Color(0xFFFFC453), fontSize = 11.sp, lineHeight = 13.sp)
		Text(score?.let { "%.1f".format(it) } ?: "—", color = Color.White, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
	}
}

@Composable
private fun LibraryCardView(row: LibraryTitle, layout: Int, click: () -> Unit) {
	val e = row.entry
	val c = MaterialTheme.colorScheme
	val shape = RoundedCornerShape(14.dp)
	val card = Modifier.fillMaxWidth().clip(shape).background(c.surfaceContainer).clickable(onClick = click)
	if (layout == 2) {
		Row(card.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
			AsyncImage(e.coverUrl, null, Modifier.size(50.dp, 72.dp).clip(RoundedCornerShape(9.dp)), contentScale = ContentScale.Crop)
			Column(Modifier.weight(1f)) {
				Row(verticalAlignment = Alignment.CenterVertically) {
					Text(e.title, Modifier.weight(1f), color = c.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
					Score(e)
				}
				Text(row.summary ?: e.terms.take(3).joinToString(" · ").ifBlank { e.format.orEmpty() },
					fontSize = 11.sp, maxLines = 1, color = if (row.behind) c.error else c.onSurfaceVariant, overflow = TextOverflow.Ellipsis)
				Row(verticalAlignment = Alignment.CenterVertically) {
					Box(Modifier.weight(1f).padding(end = 10.dp)) { ProgressLine(e, c.primary, c.onSurface.copy(.12f)) }
					Text(e.progressText, fontSize = 11.sp, color = c.onSurfaceVariant)
				}
			}
		}
	} else {
		Box(card.aspectRatio(.67f)) {
			AsyncImage(e.coverUrl, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
			Spacer(Modifier.matchParentSize().background(Brush.verticalGradient(
				0f to Color.Transparent, .32f to Color.Transparent, .81f to Color.Black.copy(.8f), 1f to Color.Black.copy(.95f))))
			Score(e, Modifier.align(Alignment.TopEnd).padding(6.dp))
			Column(Modifier.align(Alignment.BottomStart).padding(if (layout == 0) 9.dp else 12.dp)) {
				Text(e.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = if (layout == 0) 12.sp else 15.sp,
					lineHeight = if (layout == 0) 15.sp else 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
				Spacer(Modifier.height(5.dp))
				val description = e.progressText
				Row(Modifier.background(Color.White.copy(.11f), RoundedCornerShape(6.dp))
					.border(1.dp, Color.White.copy(.14f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 3.dp)
					.semantics { contentDescription = description }, verticalAlignment = Alignment.CenterVertically) {
					Icon(rememberAnyDrawablePainter(if (e.isAnime) R.drawable.ic_play else R.drawable.ic_book_page),
						null, Modifier.size(11.dp), tint = Color.White.copy(.8f))
					Text(e.chapter.toString(), fontSize = 10.sp, lineHeight = 13.sp, color = Color.White)
					if (e.totalChapters > 0 || e.ongoing) {
						Spacer(Modifier.padding(horizontal = 4.dp).size(1.dp, 11.dp).background(Color.White.copy(.45f)))
						Text(if (e.totalChapters > 0) e.totalChapters.toString() else stringResource(R.string.state_ongoing), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 10.sp, lineHeight = 13.sp, color = Color.White.copy(.85f))
					}
				}
				if (e.ongoing && e.totalChapters > 0) {
					Text(stringResource(R.string.state_ongoing), color = Color.White.copy(.88f), fontSize = 10.sp, lineHeight = 14.sp)
				}
				row.summary?.let {
					Text(it, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
						color = if (row.behind) Color(0xFFFFC453) else Color.White.copy(.8f))
				}
			}
			Box(Modifier.align(Alignment.BottomCenter).padding(start = 9.dp, end = 9.dp, bottom = 4.dp)) {
				ProgressLine(e, c.primary, Color.White.copy(.28f))
			}
		}
	}
}

@Composable
private fun ResumeTitle(entry: TrackerReadingEntry, click: () -> Unit) {
	val c = MaterialTheme.colorScheme
	val shape = RoundedCornerShape(18.dp)
	Row(Modifier.fillMaxWidth().clip(shape).background(c.surfaceContainerHigh).border(1.dp, c.onSurface.copy(.12f), shape)
		.clickable(onClick = click).padding(11.dp), verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(12.dp)) {
		AsyncImage(entry.coverUrl, null, Modifier.size(40.dp, 52.dp).clip(RoundedCornerShape(9.dp)), contentScale = ContentScale.Crop)
		Column(Modifier.weight(1f)) {
			Text(if (entry.isAnime) "RESUME WATCHING" else "RESUME READING", fontSize = 10.sp, letterSpacing = 1.sp,
				fontWeight = FontWeight.Bold, color = c.primary, lineHeight = 14.sp)
			Text(entry.title, color = c.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				Text(entry.progressText, fontSize = 11.sp, lineHeight = 15.sp, color = c.onSurfaceVariant)
				Box(Modifier.weight(1f)) { ProgressLine(entry, c.primary, c.onSurface.copy(.15f)) }
			}
		}
		Icon(rememberAnyDrawablePainter(if (entry.isAnime) R.drawable.ic_play else R.drawable.ic_book_page), null,
			Modifier.size(36.dp).background(c.primary, CircleShape).padding(8.dp), tint = c.onPrimary)
	}
}
