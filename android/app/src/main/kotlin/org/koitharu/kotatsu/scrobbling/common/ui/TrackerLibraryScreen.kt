package org.koitharu.kotatsu.scrobbling.common.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerUser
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
	editProgress: suspend (TrackerReadingEntry, Int) -> Boolean,
	editEntry: suspend (TrackerReadingEntry, String?, Float?) -> Boolean,
	removeEntry: suspend (LibraryTitle, TrackerReadingEntry) -> Boolean,
	edited: () -> Unit,
) {
	val c = MaterialTheme.colorScheme
	val context = LocalContext.current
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
	val prefs = remember {
		context.getSharedPreferences("tracker_library", android.content.Context.MODE_PRIVATE)
	}
	var sort by rememberSaveable { mutableIntStateOf(prefs.getInt("sort", 0).coerceIn(0, sorts.lastIndex)) }
	var layout by rememberSaveable { mutableIntStateOf(prefs.getInt("layout", 0).coerceIn(0, layouts.lastIndex)) }
	var reversed by rememberSaveable { mutableStateOf(prefs.getBoolean("reversed", false)) }
	LaunchedEffect(sort, layout, reversed) {
		prefs.edit().putInt("sort", sort).putInt("layout", layout).putBoolean("reversed", reversed).apply()
	}
	var quickEdit by remember { mutableStateOf<LibraryTitle?>(null) }
	var quickEditDirty by remember { mutableStateOf(false) }
	var profile by remember { mutableStateOf(false) }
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
	)
	if (rows.any { it.entry.status == "REPEATING" }) {
		tabs["REPEATING"] = stringResource(if (visual) R.string.status_re_watching else R.string.status_re_reading)
	}
	tabs.putAll(linkedMapOf(
		"COMPLETED" to stringResource(R.string.ds_status_completed),
		"PLANNING" to stringResource(R.string.ds_status_planning),
		"PAUSED" to stringResource(R.string.ds_status_paused),
		"DROPPED" to stringResource(R.string.ds_status_dropped),
	))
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
	val counts = remember(rows) { rows.groupingBy { it.entry.status }.eachCount() + ("SYNC" to rows.count { it.behind }) }
	val shown = remember(filtered, status, sort) {
		val pool = filtered.filter { if (status == "SYNC") it.behind else it.entry.status == status }
		when (sort) {
			1 -> pool.sortedBy { it.entry.title.lowercase() }
			2 -> pool.sortedByDescending { it.entry.userRating ?: it.entry.rating ?: -1f }
			3 -> pool.sortedByDescending { it.entry.chapter }
			else -> pool.sortedByDescending { it.entry.updatedAt }
		}
	}
	val resume = remember(rows) {
		rows.asSequence().filter { (it.entry.status == "READING" || it.entry.status == "REPEATING") && it.entry.chapter > 0 &&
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
		val hints = listOf("Latest activity first", "Alphabetical order", "Your highest scores first", "Furthest along first")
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
	val headerUsers = remember(page, tracker) {
		val all = page?.trackers.orEmpty().mapNotNull { page?.users?.get(it) }
		val first = tracker?.let { page?.users?.get(it) }
		if (first == null) all else listOf(first) + all.filter { it.service != first.service }
	}
	val greetingUser = headerUsers.singleOrNull() ?: tracker?.let { page?.users?.get(it) }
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
				if (headerUsers.isNotEmpty()) {
					Row(
						Modifier.clickable { profile = true }
							.semantics { contentDescription = "Tracker profile" }
							.padding(horizontal = 2.dp),
					) {
						headerUsers.take(3).forEachIndexed { index, user ->
							TrackerAvatar(user, 38.dp, Modifier.offset(x = (-10 * index).dp))
						}
					}
				}
				Box(Modifier.weight(1f)) {
					Column(Modifier.fillMaxWidth().clickable(enabled = (service == null || tv) && !syncing) { accounts = true }.padding(horizontal = 6.dp)) {
						greetingUser?.let { user ->
							Text(greetingFor(user.nickname), color = c.primary, fontSize = 11.sp,
								fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
						}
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
		LazyRow(state = strip, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
			itemsIndexed(keys) { index, key ->
				val active = status == key
				val bg by animateColorAsState(if (active) c.primary else c.onSurface.copy(.065f), label = "Status")
				val ink = if (active) c.onPrimary else c.onSurfaceVariant
				val shape = when {
					keys.size == 1 -> RoundedCornerShape(20.dp)
					index == 0 -> RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 8.dp, bottomEnd = 8.dp)
					index == keys.lastIndex -> RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 20.dp, bottomEnd = 20.dp)
					else -> RoundedCornerShape(8.dp)
				}
				val pad by animateDpAsState(if (active) 16.dp else 12.dp, label = "StatusPad")
				Row(Modifier.clip(shape).background(bg).border(1.dp, c.onSurface.copy(.08f), shape).clickable { selection = key }
					.semantics { selected = active }.padding(horizontal = pad, vertical = 8.dp),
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
		var refreshing by remember { mutableStateOf(false) }
		LaunchedEffect(result) { if (result != null) refreshing = false }
		PullToRefreshBox(
			isRefreshing = refreshing,
			onRefresh = { refreshing = true; retry() },
			modifier = Modifier.fillMaxSize(),
		) {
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
					gridItems(shown) { row ->
						LibraryCardView(row, layout, click = { open(row, false) }, longClick = { quickEdit = row })
					}
				}
			}
			if (resume != null) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
				.background(Brush.verticalGradient(listOf(Color.Transparent, c.background))).padding(12.dp)) {
				ResumeTitle(resume.entry) { open(resume, true) }
			}
		}
		}
	}
	quickEdit?.let { title ->
		QuickEditSheet(
			title = title,
			visual = visual,
			editProgress = editProgress,
			editEntry = editEntry,
			removeEntry = removeEntry,
			onChanged = { quickEditDirty = true },
			onDismiss = {
				quickEdit = null
				if (quickEditDirty) {
					quickEditDirty = false
					edited()
				}
			},
		)
	}
	if (profile && headerUsers.isNotEmpty()) {
		TrackerProfileSheet(
			users = headerUsers,
			rows = rows,
			visual = visual,
			onDismiss = { profile = false },
		)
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
	val c = MaterialTheme.colorScheme
	val user = entry.userRating?.takeIf { it > 0f && it <= 10f }
	val score = user ?: entry.rating?.takeIf { it > 0f && it <= 10f }
	Row(
		modifier
			.background(if (user != null) c.primary else Color.Black.copy(.68f), CircleShape)
			.semantics {
				contentDescription = when {
					user != null -> "Your score ${"%.1f".format(user)}"
					score != null -> "Average score ${"%.1f".format(score)}"
					else -> "Not scored"
				}
			}
			.padding(horizontal = 6.dp, vertical = 3.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Text("★ ", color = if (user != null) c.onPrimary else Color(0xFFFFC453), fontSize = 11.sp, lineHeight = 13.sp)
		Text(score?.let { "%.1f".format(it) } ?: "—", color = if (user != null) c.onPrimary else Color.White,
			fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryCardView(row: LibraryTitle, layout: Int, click: () -> Unit, longClick: () -> Unit = {}) {
	val e = row.entry
	val c = MaterialTheme.colorScheme
	val shape = RoundedCornerShape(14.dp)
	val card = Modifier.fillMaxWidth().clip(shape).background(c.surfaceContainer)
		.combinedClickable(onClick = click, onLongClick = longClick)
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

private fun greetingFor(nickname: String): String {
	val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
	val part = when (hour) {
		in 5..11 -> "Good morning"
		in 12..16 -> "Good afternoon"
		in 17..21 -> "Good evening"
		else -> "Good night"
	}
	return "$part, $nickname"
}

@Composable
private fun TrackerAvatar(user: ScrobblerUser, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
	val c = MaterialTheme.colorScheme
	Box(
		modifier.size(size).clip(CircleShape).background(c.primaryContainer)
			.border(2.dp, c.background, CircleShape),
		contentAlignment = Alignment.Center,
	) {
		if (!user.avatar.isNullOrBlank()) {
			AsyncImage(user.avatar, user.nickname, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
		} else {
			Text(
				user.nickname.firstOrNull()?.uppercase() ?: "?",
				color = c.onPrimaryContainer, fontWeight = FontWeight.Bold,
				fontSize = (size.value * 0.42f).sp,
			)
		}
	}
}

private fun statusLabel(status: String, visual: Boolean): String = when (status) {
	"READING" -> if (visual) "Watching" else "Reading"
	"REPEATING" -> if (visual) "Re-watching" else "Re-reading"
	"COMPLETED" -> "Completed"
	"PLANNING" -> "Planning"
	"PAUSED" -> "Paused"
	"DROPPED" -> "Dropped"
	else -> status
}

private val EDITABLE_STATUSES = listOf("READING", "REPEATING", "COMPLETED", "PLANNING", "PAUSED", "DROPPED")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun QuickEditSheet(
	title: LibraryTitle,
	visual: Boolean,
	editProgress: suspend (TrackerReadingEntry, Int) -> Boolean,
	editEntry: suspend (TrackerReadingEntry, String?, Float?) -> Boolean,
	removeEntry: suspend (LibraryTitle, TrackerReadingEntry) -> Boolean,
	onChanged: () -> Unit,
	onDismiss: () -> Unit,
) {
	val c = MaterialTheme.colorScheme
	val scope = rememberCoroutineScope()
	ModalBottomSheet(
		onDismissRequest = onDismiss,
		sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
		shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
		containerColor = c.surface, contentColor = c.onSurface,
	) {
		Column(
			Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
				.padding(horizontal = 20.dp).padding(bottom = 28.dp),
			verticalArrangement = Arrangement.spacedBy(16.dp),
		) {
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
				AsyncImage(
					title.entry.coverUrl, null,
					Modifier.size(52.dp, 74.dp).clip(RoundedCornerShape(10.dp)),
					contentScale = ContentScale.Crop,
				)
				Column(Modifier.weight(1f)) {
					Text(title.entry.title, fontWeight = FontWeight.Bold, fontSize = 17.sp,
						maxLines = 2, overflow = TextOverflow.Ellipsis)
					Text(
						"Quick edit · saves to your tracker right away",
						color = c.onSurfaceVariant, fontSize = 12.sp,
					)
				}
			}
			title.group.forEach { entry ->
				QuickEditEntry(
					title = title,
					entry = entry,
					visual = visual,
					editProgress = editProgress,
					editEntry = editEntry,
					removeEntry = removeEntry,
					onChanged = onChanged,
					onRemoved = onDismiss,
					scope = scope,
				)
			}
		}
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickEditEntry(
	title: LibraryTitle,
	entry: TrackerReadingEntry,
	visual: Boolean,
	editProgress: suspend (TrackerReadingEntry, Int) -> Boolean,
	editEntry: suspend (TrackerReadingEntry, String?, Float?) -> Boolean,
	removeEntry: suspend (LibraryTitle, TrackerReadingEntry) -> Boolean,
	onChanged: () -> Unit,
	onRemoved: () -> Unit,
	scope: kotlinx.coroutines.CoroutineScope,
) {
	val c = MaterialTheme.colorScheme
	var status by remember(entry.service, entry.targetId) { mutableStateOf(entry.status) }
	var progress by remember(entry.service, entry.targetId) { mutableIntStateOf(entry.chapter) }
	var rating by remember(entry.service, entry.targetId) { mutableStateOf(entry.userRating ?: 0f) }
	var busy by remember(entry.service, entry.targetId) { mutableStateOf(false) }
	var confirmRemove by remember(entry.service, entry.targetId) { mutableStateOf(false) }
	val canRemove = entry.service == ScrobblerService.MAL ||
		(entry.service == ScrobblerService.ANILIST && entry.entryId > 0)
	val ratingStep = if (entry.service == ScrobblerService.MAL || entry.service == ScrobblerService.SIMKL) 1f else 0.5f

	fun run(write: suspend () -> Boolean, revert: () -> Unit) {
		if (busy) return
		busy = true
		scope.launch {
			if (write()) onChanged() else revert()
			busy = false
		}
	}

	Column(
		Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surfaceContainer)
			.padding(16.dp),
		verticalArrangement = Arrangement.spacedBy(12.dp),
	) {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Text(stringResource(entry.service.titleResId), fontWeight = FontWeight.Bold, fontSize = 15.sp)
			Spacer(Modifier.weight(1f))
			if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
		}
		FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
			EDITABLE_STATUSES.forEach { candidate ->
				val active = status == candidate
				val bg by animateColorAsState(if (active) c.primary else c.onSurface.copy(.07f), label = "EditStatus")
				Text(
					statusLabel(candidate, visual),
					color = if (active) c.onPrimary else c.onSurfaceVariant,
					fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
					modifier = Modifier.clip(CircleShape).background(bg)
						.clickable(enabled = !busy && !active) {
							val before = status
							status = candidate
							run({ editEntry(entry, candidate, null) }) { status = before }
						}
						.semantics { selected = active }
						.padding(horizontal = 12.dp, vertical = 7.dp),
				)
			}
		}
		Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
			Text(if (entry.isAnime) "Episode" else "Chapter", color = c.onSurfaceVariant, fontSize = 13.sp,
				modifier = Modifier.weight(1f))
			StepperButton("−", enabled = !busy && progress > 0) {
				val before = progress
				progress = (progress - 1).coerceAtLeast(0)
				run({ editProgress(entry, progress) }) { progress = before }
			}
			Text(
				if (entry.totalChapters > 0) "$progress / ${entry.totalChapters}" else "$progress",
				fontWeight = FontWeight.Bold, fontSize = 15.sp,
			)
			StepperButton("+", enabled = !busy) {
				val before = progress
				progress += 1
				run({ editProgress(entry, progress) }) { progress = before }
			}
		}
		Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
			Text("Your score", color = c.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.weight(1f))
			StepperButton("−", enabled = !busy && rating > 0f) {
				val before = rating
				rating = (rating - ratingStep).coerceAtLeast(0f)
				run({ editEntry(entry, null, rating) }) { rating = before }
			}
			Text(
				if (rating > 0f) "★ ${"%.1f".format(rating)}" else "★ —",
				color = if (rating > 0f) c.primary else c.onSurfaceVariant,
				fontWeight = FontWeight.Bold, fontSize = 15.sp,
			)
			StepperButton("+", enabled = !busy && rating < 10f) {
				val before = rating
				rating = (rating + ratingStep).coerceAtMost(10f)
				run({ editEntry(entry, null, rating) }) { rating = before }
			}
		}
		if (canRemove) {
			if (confirmRemove) {
				Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					Text("Remove from ${stringResource(entry.service.titleResId)}?", color = c.error,
						fontSize = 13.sp, modifier = Modifier.weight(1f))
					TextButton(onClick = { confirmRemove = false }, enabled = !busy) { Text("Keep") }
					TextButton(
						onClick = {
							run({ removeEntry(title, entry).also { if (it) onRemoved() } }) { }
						},
						enabled = !busy,
					) { Text("Remove", color = c.error) }
				}
			} else {
				TextButton(onClick = { confirmRemove = true }, enabled = !busy) {
					Text("Remove from list", color = c.error)
				}
			}
		}
	}
}

@Composable
private fun StepperButton(label: String, enabled: Boolean, click: () -> Unit) {
	val c = MaterialTheme.colorScheme
	Box(
		Modifier.size(38.dp).clip(CircleShape)
			.background(if (enabled) c.primaryContainer else c.onSurface.copy(.06f))
			.clickable(enabled = enabled, onClick = click)
			.semantics { contentDescription = if (label == "+") "Increase" else "Decrease" },
		contentAlignment = Alignment.Center,
	) {
		Text(label, color = if (enabled) c.onPrimaryContainer else c.onSurfaceVariant,
			fontSize = 18.sp, fontWeight = FontWeight.Bold)
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrackerProfileSheet(
	users: List<ScrobblerUser>,
	rows: List<LibraryTitle>,
	visual: Boolean,
	onDismiss: () -> Unit,
) {
	val c = MaterialTheme.colorScheme
	var chosen by remember(users) { mutableStateOf(users.first()) }
	val mine = remember(rows, chosen) {
		rows.mapNotNull { row -> row.group.firstOrNull { it.service == chosen.service } }
	}
	ModalBottomSheet(
		onDismissRequest = onDismiss,
		sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
		shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
		containerColor = c.surface, contentColor = c.onSurface,
	) {
		Column(Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
			Box(Modifier.fillMaxWidth().height(132.dp)) {
				if (!chosen.banner.isNullOrBlank()) {
					AsyncImage(chosen.banner, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
					Spacer(
						Modifier.matchParentSize().background(
							Brush.verticalGradient(listOf(Color.Transparent, c.surface.copy(.55f), c.surface)),
						),
					)
				} else {
					Spacer(
						Modifier.matchParentSize().background(
							Brush.linearGradient(listOf(c.primary.copy(.35f), c.tertiary.copy(.25f), Color.Transparent)),
						),
					)
				}
				Row(
					Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp),
					verticalAlignment = Alignment.Bottom,
					horizontalArrangement = Arrangement.spacedBy(14.dp),
				) {
					TrackerAvatar(chosen, 72.dp)
					Column(Modifier.padding(bottom = 6.dp)) {
						Text(chosen.nickname, fontWeight = FontWeight.Bold, fontSize = 20.sp,
							maxLines = 1, overflow = TextOverflow.Ellipsis)
						Text(stringResource(chosen.service.titleResId), color = c.onSurfaceVariant, fontSize = 13.sp)
					}
				}
			}
			if (users.size > 1) {
				LazyRow(
					contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					items(users) { user ->
						val active = user.service == chosen.service
						Row(
							Modifier.clip(CircleShape)
								.background(if (active) c.primary else c.onSurface.copy(.07f))
								.clickable { chosen = user }
								.semantics { selected = active }
								.padding(horizontal = 12.dp, vertical = 7.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(7.dp),
						) {
							TrackerAvatar(user, 22.dp)
							Text(user.nickname, color = if (active) c.onPrimary else c.onSurfaceVariant,
								fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
						}
					}
				}
			}
			val scored = mine.mapNotNull { it.userRating?.takeIf { score -> score > 0f } }
			val stats = listOf(
				"Titles" to mine.size.toString(),
				statusLabel("READING", visual) to mine.count { it.status == "READING" || it.status == "REPEATING" }.toString(),
				"Completed" to mine.count { it.status == "COMPLETED" }.toString(),
				"Planning" to mine.count { it.status == "PLANNING" }.toString(),
				"Mean score" to if (scored.isEmpty()) "—" else "%.1f".format(scored.average()),
				(if (visual) "Episodes" else "Chapters") to mine.sumOf { it.chapter }.toString(),
			)
			Column(
				Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
			) {
				stats.chunked(3).forEach { chunk ->
					Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
						chunk.forEach { (label, value) ->
							Column(
								Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
									.background(c.surfaceContainer).padding(vertical = 12.dp),
								horizontalAlignment = Alignment.CenterHorizontally,
							) {
								Text(value, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = c.primary)
								Text(label.uppercase(), color = c.onSurfaceVariant, fontSize = 10.sp,
									letterSpacing = .6.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
							}
						}
						repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
					}
				}
				Text(
					"Stats from the list loaded here · tap a cover and hold to quick-edit status, progress and score",
					color = c.onSurfaceVariant, fontSize = 12.sp,
				)
			}
		}
	}
}
