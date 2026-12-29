package org.koitharu.kotatsu.community

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.background
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.AppSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import org.koitharu.kotatsu.settings.compose.DropSauceTheme
import javax.inject.Inject

@AndroidEntryPoint
class CommunityHomeFragment : Fragment() {
	@Inject lateinit var settings: AppSettings

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) =
		ComposeView(requireContext()).apply {
			setContent {
				DropSauceTheme {
					Surface(Modifier.fillMaxSize()) {
						val mode = rememberActiveMediaType(settings)
						key(mode) { CommunityHome(mode = mode, settings = settings) }
					}
				}
			}
		}
}

/** The Community feed for the app's current mode, updating when the mode is switched. */
@Composable
internal fun rememberActiveMediaType(settings: AppSettings): CommunityMediaType {
	val changes = remember(settings) {
		settings.observe(AppSettings.KEY_HOME_MODE, AppSettings.KEY_STREAMING_KIND)
			.map { CommunityPrefs.activeMediaType(settings) }
	}
	val mode by changes.collectAsState(CommunityPrefs.activeMediaType(settings))
	return mode
}

internal fun JSONObject.str(key: String) = if (isNull(key)) "" else optString(key)
private fun JSONArray?.objects() = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

/** Runs one server call off the main thread and reports a failure instead of hiding it. */
internal typealias Api = (path: String, method: String, body: JSONObject?, done: (JSONObject) -> Unit) -> Unit

class CommunityHeader {
	var threadBack by mutableStateOf<(() -> Unit)?>(null)
	var unread by mutableIntStateOf(0)
	var alerts: () -> Unit = {}
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CommunityHome(
	header: CommunityHeader? = null,
	searchQuery: String? = null,
	mode: CommunityMediaType,
	settings: AppSettings,
	bottomInsetPx: Int = 0,
	initialPost: JSONObject? = null,
	composeRequested: Boolean = false,
	onConsumed: () -> Unit = {},
	inMainDock: Boolean = false,
	onThreadChanged: (Boolean) -> Unit = {},
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	var session by remember { mutableStateOf<CommunitySession?>(null) }
	var myId by remember { mutableLongStateOf(0L) }
	var ready by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf("") }
	fun request(path: String, method: String, body: JSONObject?, done: (JSONObject) -> Unit): Job =
		scope.launch {
			try {
				val raw = withContext(Dispatchers.IO) {
					CommunityClient(CommunityPrefs.serverUrl(context), session?.token.orEmpty()).request(path, method, body)
				}
				error = ""
				done(JSONObject(raw))
				if (path.endsWith("/report")) android.widget.Toast.makeText(context, "Report sent", android.widget.Toast.LENGTH_SHORT).show()
			} catch (e: kotlinx.coroutines.CancellationException) {
				throw e
			} catch (e: Exception) {
				error = e.message ?: "Could not reach the community server."
			}
		}
	val api: Api = { path, method, body, done -> request(path, method, body, done) }
	val revision by CommunityPrefs.sessionChanges.collectAsState()
	var resume by remember { mutableIntStateOf(0) }
	var authMessage by remember { mutableStateOf("Checking Community account…") }
	androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { resume++ }
	LaunchedEffect(revision, resume) {
		val saved = CommunityPrefs.loadSession(context)
		if (saved != session) {
			session = saved
			myId = 0L
			header?.unread = 0
		}
		ready = true
		authMessage = if (saved == null) "Sign in under Settings → Community profile." else "Checking Community account…"
		if (saved != null) try {
			myId = if (CommunityPrefs.isLocalPreview(context) && saved.provider == "local test") {
				CommunityPrefs.verify(CommunityPrefs.localTester(context))
			} else CommunityPrefs.verify(saved)
			authMessage = ""
		} catch (e: kotlinx.coroutines.CancellationException) {
			throw e
		} catch (e: Exception) {
			if (e is CommunityError && e.status == 401) {
				myId = 0L
				session = null
				authMessage = "Session expired. Open Settings → Community profile to sign in again."
			} else {
				authMessage = "Couldn’t verify your account. Check the server connection."
			}
		}
	}

	val categories = listOf("all", "posts", "chapters", "reviews", "saved")
	var hidden by org.koitharu.kotatsu.settings.compose.rememberStringSetPref("community_hidden_filters", emptySet())
	val visible = categories.filterNot { it in hidden }.ifEmpty { categories }
	var filter by remember { mutableStateOf(visible.first()) }
	LaunchedEffect(visible) { if (filter !in visible) filter = visible.first() }
	var sort by remember { mutableStateOf("hot") }
	var sortOpen by remember { mutableStateOf(false) }
	var screen by remember { mutableStateOf("feed") }
	var open by remember(searchQuery) { mutableStateOf(initialPost) }
	val notifyThread by rememberUpdatedState(onThreadChanged)
	val editing = screen == "new" || screen == "poll"
	val focused = open != null || editing
	DisposableEffect(focused) {
		notifyThread(focused)
		onDispose { notifyThread(false) }
	}
	val query by rememberUpdatedState(searchQuery)
	var showSignIn by remember { mutableStateOf(false) }
	var reload by remember { mutableIntStateOf(0) }
	var next by remember { mutableStateOf<Int?>(null) }
	var loading by remember { mutableStateOf(true) }
	var refreshing by remember { mutableStateOf(false) }
	val feedState = androidx.compose.foundation.lazy.rememberLazyListState()
	val filterState = androidx.compose.foundation.lazy.rememberLazyListState()
	LaunchedEffect(filter, sort, query) { feedState.scrollToItem(0) }
	val feed = remember { mutableStateListOf<JSONObject>() }
	fun load(offset: Int): Job {
		val search = query
		val requestedFilter = filter
		val requestedSort = sort
		val forumOnly = filter == "saved" || search != null
		val path = if (forumOnly) {
			"forum/posts?sort=$sort&offset=$offset" + (if (filter == "saved") "&saved=1" else "") + "&q=${Uri.encode(search.orEmpty())}"
		} else {
			"forum/feed?filter=$filter&sort=$sort&mediaType=${mode.apiValue}&offset=$offset"
		}
		return request(path, "GET", null) api@{
			if (search != query || requestedFilter != filter || requestedSort != sort) return@api
			if (offset == 0) feed.clear()
			feed.addAll(it.optJSONArray("items").objects().onEach { p -> if (forumOnly) p.put("kind", "post") })
			next = if (it.isNull("nextOffset")) null else it.optInt("nextOffset")
			loading = false
		}
	}
	LaunchedEffect(ready, session, filter, sort, query, reload) {
		if (!ready) return@LaunchedEffect
		if (query != null) {
			feed.clear()
			next = null
			loading = true
			kotlinx.coroutines.delay(250)
		}
		// Ends the pull-to-refresh spinner whether the request succeeded or failed.
		load(0).invokeOnCompletion { refreshing = false }
	}
	LaunchedEffect(myId, reload, resume) {
		if (header != null && myId > 0L) {
			suspend fun count(path: String, unread: (List<JSONObject>) -> Int) = try {
				unread(context.communityRequest(path).rows())
			} catch (e: kotlinx.coroutines.CancellationException) { throw e }
			catch (_: Exception) { 0 }
			header.unread = count("forum/notifications") { it.count { n -> n.optInt("seen") == 0 } } +
				count("forum/profile/inbox") { it.unreadChats().sumOf { n -> n.optInt("unread") } }
		}
	}
	val back = { screen = "feed"; open = null; reload++; Unit }
	DisposableEffect(header, focused) {
		header?.threadBack = if (focused) back else null
		onDispose { header?.threadBack = null }
	}
	DisposableEffect(header) {
		header?.alerts = {
			if (myId == 0L) showSignIn = true
			else openProfile(context,page="Notifications")
		}
		onDispose {
			header?.alerts = {}
			header?.unread = 0
		}
	}
	if (showSignIn) AlertDialog(
		onDismissRequest = { showSignIn = false },
		title = { Text("Notifications") },
		text = { Text(authMessage) },
		confirmButton = { TextButton(onClick = { showSignIn = false }) { Text("Close") } },
	)
	var postMenu by remember { mutableStateOf(false) }
	LaunchedEffect(composeRequested) {
		if (composeRequested && screen !in listOf("new", "poll", "social")) {
			postMenu = true
		}
		onConsumed()
	}
	if (postMenu) NewPostSheet(myId > 0L, authMessage, { postMenu = false }) {
		postMenu = false
		open = null
		screen = it
	}
	val bottom = with(androidx.compose.ui.platform.LocalDensity.current) { bottomInsetPx.toDp() }
	// Explore consumes system bars before the nested ComposeView sees them.
	val root = androidx.compose.ui.platform.LocalView.current
	val safeBottom = with(androidx.compose.ui.platform.LocalDensity.current) {
		val bars = androidx.core.view.ViewCompat.getRootWindowInsets(root)
		(bars?.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0).toDp()
	}
	val dockPadding = when {
		searchQuery != null -> safeBottom + 8.dp
		!inMainDock -> 96.dp
		else -> bottom
	}

	val behindDock = inMainDock && open == null && (screen == "feed" || screen == "social") && searchQuery == null
	if (behindDock) org.koitharu.kotatsu.core.ui.widgets.ObserveContinueScroll(feedState)
	// Compose lazy scrolling does not reliably dispatch Android View scroll callbacks.
	// Refresh the glass from the new layout, including posts resized by incoming media.
	if (behindDock && org.koitharu.kotatsu.core.prefs.UiPackRuntime.liveDockGlass) {
		LaunchedEffect(root, feedState) {
			val dock = root.rootView.findViewById<ViewGroup>(R.id.bottomNav) ?: return@LaunchedEffect
			snapshotFlow { feedState.layoutInfo }.collect {
				if (root.isShown && dock.isShown) {
					org.koitharu.kotatsu.main.ui.nav.refreshDockGlass(dock, false)
				}
			}
		}
	}
	val viewportBottom = if (behindDock) 0.dp else dockPadding
	// Reserve the larger obstruction once. The keyboard covers the floating dock.
	// The host can still deliver dock-height navigation insets during the hide animation.
	// Replies use only the real system bar from the window root and the keyboard.
	val viewportInsets = when {
		behindDock -> WindowInsets.ime
		focused -> WindowInsets.ime.union(WindowInsets(bottom = safeBottom + 10.dp))
		else -> WindowInsets.ime.union(WindowInsets.navigationBars).union(WindowInsets(bottom = viewportBottom))
	}
	Box(Modifier.fillMaxSize().windowInsetsPadding(viewportInsets)) {
		AnimatedContent(
			targetState = open,
			transitionSpec = {
				val entering = targetState != null
				val incoming = slideInHorizontally(tween(300)) { if (entering) it / 5 else -it / 10 }
				val outgoing = slideOutHorizontally(tween(260)) { if (entering) -it / 10 else it / 5 }
				(incoming + fadeIn(tween(210, delayMillis = 65))) togetherWith
					(outgoing + fadeOut(tween(130)))
			},
			label = "Community replies",
		) { item ->
			Column {
				if (error.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
					Text(error, Modifier.weight(1f).padding(12.dp), color = MaterialTheme.colorScheme.error)
					TextButton(onClick = { error = ""; resume++; reload++ }) { Text("Refresh") }
				}
				when {
					item != null -> Thread(item, myId, api, showBack = header == null, authMessage = authMessage, onBack = back)
					screen == "new" || screen == "poll" -> Composer(api, back, screen == "poll", header == null)
					else -> {
						if (query == null) Row(
							Modifier.fillMaxWidth().padding(end = 8.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							LazyRow(
								state = filterState,
								modifier = Modifier.weight(1f),
								contentPadding = PaddingValues(horizontal = 14.dp),
								horizontalArrangement = Arrangement.spacedBy(6.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								items(visible) { category ->
									val selected = filter == category
									val colors = MaterialTheme.colorScheme
									val fill by androidx.compose.animation.animateColorAsState(
										if (selected) colors.primary else Color.Transparent, label = "Filter fill")
									val ink by androidx.compose.animation.animateColorAsState(
										if (selected) colors.onPrimary else colors.onSurfaceVariant, label = "Filter text")
									Box(Modifier.height(46.dp).clip(CircleShape).clickable { filter = category },
										contentAlignment = Alignment.Center) {
										Text(if (category == "chapters") mode.discussionFilter else category.replaceFirstChar(Char::uppercase),
											modifier = Modifier.background(fill, CircleShape).padding(horizontal = 15.dp, vertical = 8.dp),
											color = ink, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
									}
								}
							}
							Box {
								val colors = MaterialTheme.colorScheme
								IconButton(onClick = { sortOpen = true }, modifier = Modifier.size(48.dp)) {
									Icon(painterResource(R.drawable.ic_filter_menu), "Sort by $sort",
										Modifier.size(22.dp), tint = if (sortOpen) colors.primary else colors.onSurface)
								}
								DropdownMenu(
									expanded = sortOpen, onDismissRequest = { sortOpen = false },
									modifier = Modifier.width(206.dp), shape = RoundedCornerShape(24.dp),
									containerColor = colors.surfaceContainerHigh, shadowElevation = 8.dp,
									border = BorderStroke(1.dp, colors.onSurface.copy(.10f)),
								) {
									Text("SORT POSTS", Modifier.padding(start = 22.dp, top = 9.dp, bottom = 6.dp),
										color = colors.onSurfaceVariant, fontSize = 11.sp, letterSpacing = 1.2.sp,
										fontWeight = FontWeight.Bold)
									for ((option, icon) in listOf("hot" to R.drawable.ic_local_fire,
										"new" to R.drawable.ic_sort_latest, "top" to R.drawable.ic_trophy)) {
										val active = sort == option
										val ink = if (active) colors.primary else colors.onSurface
										Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(16.dp))
											.background(if (active) ink.copy(.13f) else Color.Transparent)
											.clickable { sort = option; sortOpen = false }.semantics { selected = active }
											.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
											verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
											Icon(painterResource(icon), null, Modifier.size(20.dp), tint = ink)
											Text(option.replaceFirstChar(Char::uppercase), Modifier.weight(1f), color = ink,
												fontSize = 14.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium)
											if (active) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp), tint = ink)
										}
									}
									HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
									Text("VISIBLE FILTERS", Modifier.padding(start = 22.dp, top = 6.dp, bottom = 6.dp),
										color = colors.onSurfaceVariant, fontSize = 11.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold)
									for (key in categories) {
										val shown = key in visible
										DropdownMenuItem(
											text = { Text(if (key == "chapters") mode.discussionFilter else key.replaceFirstChar(Char::uppercase)) },
											enabled = !shown || visible.size > 1,
											trailingIcon = { Checkbox(checked = shown, onCheckedChange = null) },
											onClick = {
												val nextVisible = if (shown) visible - key else visible + key
												hidden = (categories - nextVisible.toSet()).toSet()
												if (filter !in nextVisible) filter = nextVisible.first()
											},
										)
									}
								}
							}
						}
						HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
						if (loading && error.isBlank()) LinearProgressIndicator(Modifier.fillMaxWidth())
						val pullState = rememberPullToRefreshState()
						PullToRefreshBox(
							isRefreshing = refreshing,
							onRefresh = { refreshing = true; error = ""; reload++ },
							modifier = Modifier.fillMaxWidth().weight(1f),
							state = pullState,
							indicator = {
								PullToRefreshDefaults.LoadingIndicator(pullState, refreshing, Modifier.align(Alignment.TopCenter))
							},
						) {
							LazyColumn(
								Modifier.fillMaxSize().clip(
									androidx.compose.foundation.shape.RoundedCornerShape(
										topStart = androidx.compose.ui.res.dimensionResource(R.dimen.cover_corner_large),
										topEnd = androidx.compose.ui.res.dimensionResource(R.dimen.cover_corner_large),
									),
								),
								state = feedState,
								contentPadding = PaddingValues(bottom = if (behindDock) bottom + 8.dp else 8.dp),
							) {
								items(feed, key = { "${it.str("kind")}-${it.optLong("id")}" }) { post ->
									PostCard(post, myId, api, false, { reload++ }) { open = post }
									HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
								}
								next?.let { offset -> item { TextButton(onClick = { load(offset) }) { Text("Load more") } } }
								if (!loading && feed.isEmpty()) item { Text("No ${when (filter) { "all" -> "posts"; "chapters" -> mode.discussionFilter.lowercase(); else -> filter }} yet.", Modifier.padding(32.dp)) }
							}
						}
					}
				}
			}
		}
		if (screen == "social") CommunityFeedScreen(settings, openComposerTick = 1, onComposerClosed = back)
		if (searchQuery == null && !inMainDock && open == null && screen == "feed" && session != null) {
			ExtendedFloatingActionButton(onClick = { postMenu = true }, modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)) {
				Icon(painterResource(R.drawable.ic_add), null)
				Spacer(Modifier.width(8.dp))
				Text("New post")
			}
		}
	}
}

internal fun ago(stamp: String): String = runCatching {
	val then = java.time.LocalDateTime.parse(stamp.replace(' ', 'T')).toInstant(java.time.ZoneOffset.UTC)
	val minutes = java.time.Duration.between(then, java.time.Instant.now()).toMinutes()
	when {
		minutes < 60 -> "${minutes.coerceAtLeast(0)}m"
		minutes < 1440 -> "${minutes / 60}h"
		else -> "${minutes / 1440}d"
	}
}.getOrDefault("")

private fun mediaUrl(context: android.content.Context, url: String) =
	if (url.startsWith("http")) url else CommunityPrefs.serverUrl(context) + "/" + url.trimStart('/')

@Composable
private fun Author(item: JSONObject, extra: String = "", badge: String? = null) {
	val context = LocalContext.current
	val id = item.optLong("user_id", item.optLong("userId"))
	Row(Modifier.clickable(enabled = id > 0 && item.optInt("deleted") == 0) { openProfile(context,id) },
		verticalAlignment = Alignment.CenterVertically) {
		val name = item.str("pseudo").ifBlank { "Reader" }
		AvatarBadge(name, item.str("avatar_url").ifBlank { item.str("avatarUrl") }, 32)
		Spacer(Modifier.width(8.dp))
		val time = ago(item.str("created_at").ifBlank { item.str("createdAt") })
		Text(name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge,
			fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
		if (item.str("role") == "admin" && item.optInt("deleted") == 0) AdminBadge()
		if (badge != null) {
			Spacer(Modifier.width(6.dp))
			Surface(shape = RoundedCornerShape(5.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .09f), contentColor = MaterialTheme.colorScheme.onSurface) {
				Text(badge, Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
					style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
			}
		}
		for (detail in listOf(extra, time).filter { it.isNotBlank() }) {
			Text("  ·  $detail", style = MaterialTheme.typography.labelMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
		}
	}
}

@Composable
internal fun VotePill(item: JSONObject, path: String, api: Api) {
	var score by remember(item) { mutableIntStateOf(item.optInt("score")) }
	var mine by remember(item) { mutableIntStateOf(item.optInt("my_vote", item.optInt("myVote"))) }
	fun vote(value: Int) {
		val target = if (mine == value) 0 else value
		api(path, "PUT", JSONObject().put("value", target)) { score += target - mine; mine = target }
	}
	Surface(shape = CircleShape, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .065f), contentColor = MaterialTheme.colorScheme.onSurface) {
		Row(verticalAlignment = Alignment.CenterVertically) {
			IconButton(onClick = { vote(1) }, Modifier.size(36.dp)) {
				Icon(painterResource(R.drawable.ic_expand_more), "Upvote", Modifier.rotate(180f), tint = if (mine == 1) MaterialTheme.colorScheme.primary else LocalContentColor.current)
			}
			Text("$score", style = MaterialTheme.typography.labelLarge)
			IconButton(onClick = { vote(-1) }, Modifier.size(36.dp)) {
				Icon(painterResource(R.drawable.ic_expand_more), "Downvote", tint = if (mine == -1) MaterialTheme.colorScheme.error else LocalContentColor.current)
			}
		}
	}
}

/** Overflow menu. Delete asks first and only shows on your own content. */
internal fun reportContent(api: Api, path: String) {
	val target = if (path.startsWith("comments/")) "forum/chapter-$path" else path
	api("$target/report", "POST", JSONObject().put("reason", "Reported from the app")) {}
}

@Composable
internal fun More(mine: Boolean, deletePath: String?, authorId: Long, api: Api, onDeleted: () -> Unit, report: (() -> Unit)?) {
	var menu by remember { mutableStateOf(false) }
	var confirm by remember(deletePath) { mutableStateOf(false) }
	var editing by remember(deletePath) { mutableStateOf(false) }
	if (editing && mine && deletePath != null) EditCommunityText(deletePath, close = { editing = false }, saved = onDeleted)
	Box {
		IconButton(onClick = { menu = true }) { Icon(painterResource(R.drawable.ic_more_vert), "More") }
		DropdownMenu(menu, { menu = false }) {
			if (mine && deletePath != null) {
				DropdownMenuItem({ Text("Edit") }, { menu = false; editing = true }, leadingIcon = { Icon(painterResource(R.drawable.ic_edit), null) })
				DropdownMenuItem({ Text("Delete") }, { menu = false; confirm = true }, leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null) })
			}
			if (!mine) {
				report?.let { DropdownMenuItem({ Text("Report") }, { menu = false; it() }) }
				DropdownMenuItem({ Text("Block user") }, { menu = false; api("forum/blocks/$authorId", "PUT", null) { onDeleted() } })
			}
		}
	}
	if (confirm && deletePath != null) AlertDialog(
		onDismissRequest = { confirm = false },
		title = { Text("Delete this?") },
		text = { Text("It cannot be restored from the app.") },
		confirmButton = { TextButton(onClick = { confirm = false; api(deletePath, "DELETE", null) { onDeleted() } }) { Text("Delete") } },
		dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
	)
}

@Composable
private fun PostHeading(post: JSONObject, full: Boolean, sourceRef: JSONObject? = null) {
	val where = post.str("slug").let { if (it.isNotBlank()) "y/$it" else post.str("work_title") }
	val spot = when {
		!post.isNull("timestamp_sec") -> post.optInt("timestamp_sec").let { "at %d:%02d".format(it / 60, it % 60) }
		!post.isNull("page_number") -> "page ${post.optInt("page_number")}"
		!post.isNull("block_index") -> "paragraph ${post.optInt("block_index") + 1}"
		else -> ""
	}
	val contextLabel = listOf(where, spot).filter { it.isNotBlank() }.joinToString(" · ")
	if (contextLabel.isNotBlank()) Text(contextLabel, style = MaterialTheme.typography.labelLarge,
		color = MaterialTheme.colorScheme.primary, maxLines = if (full) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
	val title = sourceRef?.str("chapterTitle").orEmpty().ifBlank { post.str("title") }
	if (sourceRef != null && title.isNotBlank()) ChapterSourceTitle(title, sourceRef)
	else if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun PostCard(post: JSONObject, myId: Long, api: Api, full: Boolean, onChanged: () -> Unit, onOpen: () -> Unit) {
	val context = LocalContext.current
	val kind = post.str("kind")
	val id = post.optLong("id")
	val author = post.optLong("user_id")
	var saved by remember(post) { mutableStateOf(post.optInt("saved") == 1) }
	Column(Modifier.fillMaxWidth().clickable(enabled = !full, onClick = onOpen).padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
		Author(post)
		PostHeading(post, full)
		if (!post.isNull("rating")) Text("★".repeat(post.optInt("rating")), color = MaterialTheme.colorScheme.primary)
		Body(post, if (full) Int.MAX_VALUE else 4, api)
		Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
			votePath(kind, id)?.let { VotePill(post, it, api) }
			Row(Modifier.clip(CircleShape).clickable(enabled = !full, onClick = onOpen)
				.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(6.dp)) {
				Icon(painterResource(R.drawable.ic_novel_comments), "Comments", Modifier.size(19.dp))
				Text(post.optInt("replies", post.optInt("comment_count", post.optInt("reply_count"))).toString(),
					style = MaterialTheme.typography.labelLarge, maxLines = 1)
			}
			Spacer(Modifier.weight(1f))
			if (kind == "post") IconButton(onClick = { api("forum/posts/$id/save", if (saved) "DELETE" else "PUT", null) { saved = !saved } }) {
				Icon(painterResource(if (saved) R.drawable.ic_bookmark_added else R.drawable.ic_bookmark), "Save")
			}
			IconButton(onClick = {
				val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
					.putExtra(android.content.Intent.EXTRA_TEXT, "${post.str("title")}\n${post.str("body")}".trim())
				context.startActivity(android.content.Intent.createChooser(send, null))
			}) { Icon(painterResource(R.drawable.ic_share), "Share") }
			val deletePath = when (kind) {
				"chapter" -> post.optLong("comment_id").takeIf { it > 0 }?.let { "comments/$it" }
				"post" -> "forum/posts/$id"
				"review" -> "forum/reviews/$id"
				"social" -> "forum/social/$id"
				else -> null
			}
			if (deletePath != null && author > 0) More(author == myId, deletePath, author, api, onChanged) {
				reportContent(api, deletePath)
			}
		}
	}
	if (full) HorizontalDivider(thickness = 4.dp, color = MaterialTheme.colorScheme.surfaceContainer)
}

@Composable
internal fun Body(item: JSONObject, lines: Int = Int.MAX_VALUE, api: Api? = null) {
	var shown by remember(item) { mutableStateOf(!(item.optInt("spoiler") == 1 || item.optBoolean("spoiler"))) }
	if (!shown) AssistChip(onClick = { shown = true }, label = { Text("Spoiler, tap to show") })
	else {
		if (item.str("body").isNotBlank()) CommunityText(item.str("body"), lines,
			if (item.str("title").isBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
		item.optJSONObject("quoteCard")?.let { QuoteCardPreview(quoteDraftFromJson(it)) }
		if (api != null) {
			val image = item.str("image_url").ifBlank { item.str("imageUrl") }
			if (image.isNotBlank()) CommunityImage(mediaUrl(LocalContext.current, image))
			item.optJSONObject("poll")?.let { PollResults(it, api) }
		}
	}
}

private fun votePath(kind: String, id: Long) = when (kind) {
	"post" -> "forum/posts/$id/vote"
	"social" -> "social/posts/$id/vote"
	"review" -> "forum/reviews/$id/vote"
	else -> null
}

@Composable
internal fun Alerts(api: Api, onBack: () -> Unit, me: Long, header: CommunityHeader?, mode: CommunityMediaType, onOpen: (JSONObject) -> Unit) {
	BackHandler(onBack = onBack)
	val context = LocalContext.current
	var filter by remember { mutableStateOf("All") }
	var messages by remember(me) { mutableStateOf(emptyList<JSONObject>()) }
	var alerts by remember { mutableStateOf(emptyList<JSONObject>()) }
	var following by remember { mutableStateOf(emptyList<JSONObject>()) }
	var suggested by remember { mutableStateOf(emptyList<JSONObject>()) }
	var refresh by remember { mutableIntStateOf(0) }
	var loaded by remember { mutableStateOf(false) }
	androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { refresh++ }
	LaunchedEffect(refresh) {
		api("forum/profile/inbox", "GET", null) { messages = it.rows().unreadChats() }
		api("forum/notifications", "GET", null) {
			alerts = it.rows()
			loaded = true
			header?.unread = alerts.count { n -> n.optInt("seen")==0 } + messages.sumOf { m -> m.optInt("unread") }
		}
	}
	LaunchedEffect(filter, refresh) {
		if (filter=="Following") {
			api("forum/profile/people?type=suggested","GET",null) {
				suggested=it.rows()
				api("forum/feed?filter=following&sort=new&mediaType="+mode.apiValue,"GET",null) { result ->
					following=result.rows()
				}
			}
		}
	}
	val unread = alerts.count { it.optInt("seen")==0 }
	ProfileBar("Notifications",onBack) {
		ProfileIcon(R.drawable.ic_search,"Search readers") {openProfile(context,page="Readers")}
		ProfileIcon(R.drawable.ic_novel_comments,"Messages") {openProfile(context,page="Messages")}
		IconButton(enabled=unread>0,onClick={
			api("forum/notifications","PUT",null) {
				alerts=it.rows()
				header?.unread=messages.sumOf { m -> m.optInt("unread") }
			}
		}) { Icon(painterResource(R.drawable.ic_check),"Mark Community alerts as read") }
	}
	Box(Modifier.padding(horizontal=16.dp)) {
		ProfileSections(listOf("All","Unread","Following"),filter,MaterialTheme.colorScheme.primary) {filter=it}
	}
	LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(),contentPadding=PaddingValues(horizontal=12.dp)) {
		if(filter=="Following") {
			if(following.isEmpty()) item { Text("Posts by people you follow will appear here.",Modifier.padding(16.dp)) }
			items(following) { post -> PostCard(post,me,api,false,{refresh++}) { onOpen(post) } }
			if(suggested.isNotEmpty()) item { Text("Suggested readers",Modifier.padding(vertical=12.dp),fontWeight=FontWeight.Bold) }
			items(suggested,key={it.getLong("id")}) { ReaderRow(it,me) }
		} else {
			item { CommunityAlertSwitch() }
			items(messages, key = { "dm-${it.optLong("id")}" }) { member ->
				ListItem(
					leadingContent = { AvatarBadge(member.str("pseudo"), member.str("avatar_url"), 44) },
					headlineContent = { Text(member.str("pseudo"), fontWeight = FontWeight.Bold) },
					supportingContent = { Text(if (member.str("state") == "request") "Message request" else "${member.optInt("unread")} unread in chat") },
					trailingContent = { Icon(painterResource(R.drawable.ic_novel_comments), null, tint = MaterialTheme.colorScheme.primary) },
					modifier = Modifier.clickable { openProfile(context, member.optLong("id"), "Chat") }
				)
			}
			val visible=alerts.filter { filter=="All" || it.optInt("seen")==0 }
			if(!loaded) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
			else if(visible.isEmpty() && messages.isEmpty()) item { Text(if(filter=="Unread") "You’re all caught up." else "No notifications yet.",Modifier.padding(24.dp)) }
			items(visible) { n ->
				val actor=n.optLong("actor_id")
				val name=n.str("pseudo")
				val event=when(n.str("event")) {
					"mention" -> " mentioned you"
					"follow" -> " followed you"
					else -> " replied to you"
				}
				ListItem(
					leadingContent={Box(Modifier.clickable {openProfile(context,actor)}) { AvatarBadge(name,n.str("avatar_url"),44) }},
					headlineContent={Text(name+event,fontWeight=if(n.optInt("seen")==0) FontWeight.Bold else FontWeight.Normal)},
					supportingContent={Text(ago(n.str("created_at")))},
					trailingContent={if(n.optInt("seen")==0) Spacer(Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary,CircleShape))},
					modifier=Modifier.clickable {
						when(val kind=n.str("kind")) {
							"member" -> openProfile(context,actor)
							"review","social" -> api("forum/targets/$kind/${n.optLong("target_id")}","GET",null,onOpen)
							"chapter" -> onOpen(JSONObject().put("kind","chapter").put("thread_id",n.optLong("target_id")).put("title","Discussion"))
							else -> api("forum/posts/${n.optLong("target_id",n.optLong("post_id"))}","GET",null) {
								it.rows().firstOrNull()?.let { post -> onOpen(post.put("kind","post")) }
							}
						}
					},
				)
			}
		}
	}
}

internal data class CommentRow(val depth: Int, val comment: JSONObject, val opId: Long = 0)

internal fun commentRows(
	tree: List<JSONObject>, collapsed: List<Long>, depth: Int = 0, opId: Long = 0,
): List<CommentRow> = buildList {
	for (entry in tree) {
		add(CommentRow(depth, entry, opId))
		if (entry.optLong("id") !in collapsed) {
			addAll(commentRows(entry.optJSONArray("replies").objects(), collapsed, depth + 1, opId))
		}
	}
}

@Composable
private fun CommentHeart(comment: JSONObject, base: String, api: Api) {
	val heart = "❤️"
	val reaction = remember(comment) {
		comment.optJSONArray("reactions").objects().firstOrNull { it.str("emoji") == heart }
			?: JSONObject().put("emoji", heart)
	}
	var selected by remember(comment) { mutableStateOf(reaction.optBoolean("reacted")) }
	var count by remember(comment) { mutableIntStateOf(reaction.optInt("count")) }
	val colors = MaterialTheme.colorScheme
	Surface(
		checked = selected,
		onCheckedChange = {
			api("$base/reactions", "PUT", JSONObject().put("emoji", heart)) { result ->
				val reacted = result.getBoolean("reacted")
				if (reacted != selected) count = (count + if (reacted) 1 else -1).coerceAtLeast(0)
				selected = reacted
				// Keep the backing row current when the lazy list recycles this composable.
				val reactions = comment.optJSONArray("reactions") ?: JSONArray().also { comment.put("reactions", it) }
				if (reactions.objects().none { it === reaction }) reactions.put(reaction)
				reaction.put("reacted", selected).put("count", count)
			}
		},
		shape = CircleShape,
		color = if (selected) colors.surfaceContainerHighest else androidx.compose.ui.graphics.Color.Transparent,
		contentColor = if (selected) colors.onSurface else colors.outline,
	) {
		Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(5.dp)) {
			Icon(painterResource(if (selected) R.drawable.ic_heart else R.drawable.ic_heart_outline),
				if (selected) "Remove heart" else "Add heart", Modifier.size(20.dp))
			if (count > 0) Text(count.toString(), style = MaterialTheme.typography.labelLarge)
		}
	}
}

@Composable
internal fun CommunityReply(
	comment: JSONObject, depth: Int, kind: String, myId: Long, api: Api,
	collapsed: MutableList<Long>, opId: Long, reload: () -> Unit, reply: (JSONObject) -> Unit,
) {
	val id = comment.optLong("id")
	val author = comment.optLong("user_id", comment.optLong("userId"))
	val deleted = comment.optInt("deleted") == 1 || comment.optBoolean("deleted")
	val count = comment.optJSONArray("replies")?.length() ?: 0
	val hidden = count > 0 && id in collapsed
	val base = when (kind) {
		"chapter" -> "comments/$id"
		"review" -> "forum/review-replies/$id"
		"social" -> "forum/social-replies/$id"
		else -> "forum/comments/$id"
	}
	val time = comment.optInt("timestampSec", -1)
	val extra = if (time >= 0) "%d:%02d".format(time / 60, time % 60) else ""
	val toggle = if (count == 0) Modifier else Modifier
		.clickable(onClickLabel = if (hidden) "Show replies" else "Hide replies") {
			if (hidden) collapsed.remove(id) else collapsed.add(id)
		}.semantics { stateDescription = if (hidden) "Collapsed" else "Expanded" }
	Row(Modifier.fillMaxWidth().then(toggle).height(IntrinsicSize.Min).padding(horizontal = if (kind == "chapter") 0.dp else 12.dp)) {
		repeat(depth.coerceAtMost(5)) {
			Box(Modifier.padding(end = 10.dp).width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
		}
		Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
			val badge = when {
				deleted -> null
				kind == "chapter" && depth == 0 -> when (comment.optInt("arrivalRank")) {
					1 -> "1st"
					2 -> "2nd"
					3 -> "3rd"
					else -> null
				}
				kind != "chapter" && author > 0 && author == opId -> "OP"
				else -> null
			}
			Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
				Box(Modifier.weight(1f)) { Author(comment, extra, badge) }
				if (!deleted) More(author == myId, base, author, api, reload) { reportContent(api, base) }
			}
			if (deleted) Text("Deleted comment", color = MaterialTheme.colorScheme.onSurfaceVariant)
			else Body(comment, api = api)
			if (!deleted && (kind == "chapter" || kind == "post")) {
				Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
					VotePill(comment, "$base/vote", api)
					TextButton(onClick = { reply(comment) }) { Text("Reply") }
					if (kind == "chapter") CommentHeart(comment, base, api)
				}
			}
			if (hidden) {
				val total = remember(comment) { commentRows(listOf(comment), emptyList()).size - 1 }
				Text(if (total == 1) "View 1 reply" else "View $total replies",
					style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
			}
		}
	}
}

/** One discussion screen for forum posts, chapters and episodes, reviews and old feed posts. */
@Composable
internal fun Thread(post: JSONObject, myId: Long, api: Api, showBack: Boolean = true, authMessage: String = "Sign in under Settings → Community profile.", onBack: () -> Unit) {
	BackHandler(onBack = onBack)
	val kind = post.str("kind")
	val id = post.optLong("id")
	val path = when (kind) {
		"chapter" -> "threads/${post.optLong("thread_id")}/comments"
		"review" -> "forum/reviews/$id/replies"
		"social" -> "social/posts/$id/replies"
		else -> "forum/posts/$id/comments"
	}
	val nested = kind == "post" || kind == "chapter"
	val collapsed = remember(kind, path) { mutableStateListOf<Long>() }
	var replyTo by remember { mutableStateOf<JSONObject?>(null) }
	var draft by remember { mutableStateOf("") }
	var poll by remember { mutableStateOf(emptyList<String>()) }
	val passage = post.optInt("block_index", -1).takeIf { kind == "chapter" && it >= 0 }
	val readPath = when {
		passage != null -> "threads/${post.optLong("thread_id")}/passages/$passage/comments"
		kind == "chapter" -> "$path?size=50&sort=top"
		else -> path
	}
	val media = rememberDraftMedia(readPath)
	var loaded by remember(readPath) { mutableStateOf(false) }
	var sourceRef by remember(readPath) { mutableStateOf<JSONObject?>(null) }
	var tree by remember(readPath) { mutableStateOf(emptyList<JSONObject>()) }
	fun load() = api(readPath, "GET", null) {
		loaded = true
		sourceRef = it.optJSONObject("sourceRef")
		tree = it.optJSONArray(if (kind == "chapter") "content" else "items").objects()
	}
	LaunchedEffect(readPath) { load() }
	val comments = commentRows(tree, collapsed, opId = if (kind == "chapter") 0L else post.optLong("user_id", post.optLong("userId")))

	if (showBack) IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), "Back") }
	Column(Modifier.fillMaxSize()) {
		LazyColumn(Modifier.weight(1f)) {
			item {
				// Episode and chapter previews come from the comments themselves.
				// Keep the original row with its replies, votes and moderation controls.
				if (kind == "chapter") {
					Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
						verticalArrangement = Arrangement.spacedBy(6.dp)) {
						PostHeading(post, full = true, sourceRef = sourceRef)
					}
					HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
				} else PostCard(post, myId, api, true, onBack) {}
			}
			if (loaded && comments.isEmpty()) item { Text("No comments yet.", Modifier.padding(16.dp)) }
			items(comments, key = { it.comment.optLong("id") }) { (depth, c, opId) ->
				// The reader sheet already provides its own margins.
				Box(Modifier.fillMaxWidth().padding(horizontal = if (kind == "chapter") 16.dp else 0.dp)) {
					CommunityReply(c, depth, kind, myId, api, collapsed, opId, { replyTo = null; load() }, { replyTo = it })
				}
			}
		}
		if (myId == 0L) {
			Text(authMessage,
				Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant)
		}
		Column {
			replyTo?.let { TextButton(onClick = { replyTo = null }) { Text("Replying to ${it.str("pseudo")}. Cancel") } }
			Row(Modifier.padding(horizontal = 12.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
				MediaTools(media, commentImages = true) { draft += it }
				if (nested) PollAttachment(poll) { poll = it }
			}
			Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
				KeyboardMedia(media) {
					MentionField(draft, { draft = it }, Modifier.weight(1f).then(media.receiver()), outlined = true, maxLines = 4, placeholder = { Text(if (poll.isEmpty()) "Add a comment" else "Poll question") }, shape = MaterialTheme.shapes.extraLarge)
				}
				IconButton(enabled = myId > 0L && !media.uploading && (draft.isNotBlank() || (media.url.isNotEmpty() && poll.isEmpty())), onClick = {
					val body = JSONObject().put("body", media.body(draft))
					if (passage != null) body.put("blockIndex", passage)
					if (poll.isNotEmpty()) body.put("poll", JSONArray(poll))
					replyTo?.let { body.put("parentId", it.optLong("id")) }
					api(path, "POST", body) { draft = ""; media.clear(); poll = emptyList(); replyTo = null; load() }
				}) { Icon(painterResource(R.drawable.ic_arrow_up), "Post comment") }
			}
		}
	}
}

@Composable
private fun Composer(api: Api, onDone: () -> Unit, isPoll: Boolean, showClose: Boolean) {
	BackHandler(onBack = onDone)
	var poll by remember { mutableStateOf(listOf("", "")) }
	var selected by remember { mutableStateOf<JSONObject?>(null) }
	var choosing by remember { mutableStateOf(false) }
	var title by remember { mutableStateOf("") }
	var body by remember { mutableStateOf("") }
	var spoiler by remember { mutableStateOf(false) }
	val media = rememberDraftMedia()
	val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
		if (uri != null) media.attach(uri)
	}
	val c = MaterialTheme.colorScheme
	val valid = !media.uploading && selected != null && title.isNotBlank() && (!isPoll || poll.validPoll())
	if (choosing) CommunityPicker(api, { choosing = false }) {
		selected = it
		choosing = false
	}
	Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
		Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
			if (showClose) IconButton(onClick = onDone) { Icon(painterResource(R.drawable.ic_close), "Close") }
			PostBadge(if (isPoll) R.drawable.ic_community_poll else R.drawable.ic_novel_comments)
			Spacer(Modifier.width(10.dp))
			Text(if (isPoll) "New poll" else "Discussion", Modifier.weight(1f),
				style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
			Button(enabled = valid, onClick = {
				api("forum/posts", "POST", JSONObject().put("communityId", selected?.optLong("id"))
					.put("title", title.trim()).put("body", body).put("spoiler", spoiler).put("imageUrl", media.url)
					.apply { if (isPoll) put("poll", JSONArray(poll)) }) { onDone() }
			}) { Text("Publish", fontWeight = FontWeight.Bold) }
		}
		Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
			Surface(onClick = { choosing = true }, shape = CircleShape, color = c.surfaceContainerHigh) {
				Row(Modifier.padding(start = 14.dp, end = 10.dp).heightIn(min = 44.dp),
					verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					Text("y/", color = c.primary, fontWeight = FontWeight.Black)
					Text(selected?.str("slug") ?: "Choose community", Modifier.weight(1f, fill = false),
						style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
					Icon(painterResource(R.drawable.ic_expand_more), null, Modifier.size(18.dp))
				}
			}
			Surface(shape = RoundedCornerShape(22.dp), color = c.surfaceContainer) {
				Column {
					KeyboardMedia(media) {
						MentionField(title, { title = it }, Modifier.fillMaxWidth().then(media.receiver()), maxLength = 300,
							placeholder = { Text(if (isPoll) "Ask a question" else "Give it a title", style = MaterialTheme.typography.titleLarge) },
							textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
							colors = editorColors(), maxLines = 3)
					}
					HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = c.outlineVariant.copy(alpha = .5f))
					KeyboardMedia(media) {
						MentionField(body, { body = it }, Modifier.fillMaxWidth().then(media.receiver()),
							placeholder = { Text(if (isPoll) "Add context (optional)" else "What’s on your mind?") },
							colors = editorColors(), minLines = if (isPoll) 2 else 5, maxLines = 10)
					}
					AttachmentBar(media, { picker.launch("image/*") }) { body += it }
				}
			}
			if (isPoll) PollFields(poll) { poll = it }
			Surface(onClick = { spoiler = !spoiler }, shape = RoundedCornerShape(18.dp), color = c.surfaceContainerLow) {
				Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
					verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
					Icon(painterResource(R.drawable.ic_visibility_off), null, Modifier.size(20.dp), tint = c.onSurfaceVariant)
					Text("Mark as spoiler", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
					Switch(checked = spoiler, onCheckedChange = null)
				}
			}
			Spacer(Modifier.height(12.dp))
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommunityPicker(api: Api, close: () -> Unit, select: (JSONObject) -> Unit) {
	var query by remember { mutableStateOf("") }
	var creating by remember { mutableStateOf(false) }
	var name by remember { mutableStateOf("") }
	var refresh by remember { mutableIntStateOf(0) }
	var communities by remember { mutableStateOf<List<JSONObject>?>(null) }
	val joined = remember { mutableStateListOf<Long>() }
	LaunchedEffect(query, refresh) {
		val search = query
		if (search.isNotEmpty()) kotlinx.coroutines.delay(250)
		api("forum/communities?q=${Uri.encode(search)}", "GET", null) {
			if (search == query) communities = it.optJSONArray("items").objects()
		}
	}
	ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
		Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp).padding(bottom = 16.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp)) {
			Row(verticalAlignment = Alignment.CenterVertically) {
				Text(if (creating) "New community" else "Post to", Modifier.weight(1f),
					style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
				IconButton(onClick = close) { Icon(painterResource(R.drawable.ic_close), "Close") }
			}
			if (creating) {
				OutlinedTextField(name, { name = it.lowercase() }, Modifier.fillMaxWidth(), singleLine = true,
					shape = RoundedCornerShape(18.dp), prefix = { Text("y/") },
					supportingText = { Text("3–40 letters, numbers or underscores") })
				Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
					TextButton(onClick = { creating = false }) { Text("Back") }
					Button(enabled = name.matches(Regex("[a-z0-9_]{3,40}")), onClick = {
						api("forum/communities", "POST", JSONObject().put("slug", name), select)
					}) { Text("Create") }
				}
			} else {
				TextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = CircleShape,
					colors = editorColors(MaterialTheme.colorScheme.surfaceContainerHighest),
					leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) }, placeholder = { Text("Search communities") })
				TextButton(onClick = { creating = true }) {
					Icon(painterResource(R.drawable.ic_add), null)
					Text("Create community")
				}
				if (communities == null) LinearProgressIndicator(Modifier.fillMaxWidth())
				if (communities?.isEmpty() == true) Text("No communities found")
				LazyColumn(Modifier.weight(1f, fill = false)) {
					items(communities.orEmpty()) { community ->
						val id = community.optLong("id")
						Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
							Column(Modifier.weight(1f).clickable { select(community) }.padding(vertical = 14.dp)) {
								Text("y/${community.str("slug")}", fontWeight = FontWeight.Bold)
								Text("${community.optInt("members")} members", style = MaterialTheme.typography.bodySmall)
							}
							FilledTonalButton(enabled = id !in joined, onClick = {
								api("forum/communities/$id/join", "PUT", null) { joined.add(id); refresh++ }
							}) { Text(if (id in joined) "Joined" else "Join") }
						}
					}
				}
			}
		}
	}
}


@Composable
internal fun PopularPosts(
	mode: org.koitharu.kotatsu.home.ui.model.HomeMode,
	tvMovies: Boolean,
	onOpen: (JSONObject?) -> Unit,
) {
	val context = LocalContext.current
	val media = when (mode) {
		org.koitharu.kotatsu.home.ui.model.HomeMode.MANGA -> CommunityMediaType.MANGA
		org.koitharu.kotatsu.home.ui.model.HomeMode.NOVEL -> CommunityMediaType.NOVEL
		else -> if (tvMovies) CommunityMediaType.MOVIES else CommunityMediaType.ANIME
	}
	var posts by remember(media) { mutableStateOf<List<JSONObject>>(emptyList()) }
	LaunchedEffect(media) {
		val token = CommunityPrefs.loadSession(context)?.token.orEmpty()
		try {
			posts = withContext(Dispatchers.IO) {
				val api = CommunityClient(CommunityPrefs.serverUrl(context), token)
				val path = "forum/feed?sort=top&filter=posts&mediaType=${media.apiValue}"
				JSONObject(api.request(path, "GET")).optJSONArray("items").objects().take(3)
			}
		} catch (e: kotlinx.coroutines.CancellationException) {
			throw e
		} catch (_: Exception) {
			// Discover stays usable offline. The full feed offers connection details.
		}
	}
	Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
		Text("Popular Posts", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
		TextButton(onClick = { onOpen(null) }) { Text("See Community") }
	}
	if (posts.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
		items(posts) { post ->
			Surface(
				onClick = { onOpen(post) }, modifier = Modifier.width(272.dp),
				shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
				color = MaterialTheme.colorScheme.surfaceContainerHigh,
			) {
				Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
					Author(post)
					val topic = post.str("slug").let { if (it.isBlank()) post.str("work_title") else "y/$it" }
					if (topic.isNotBlank()) Text(topic, color = MaterialTheme.colorScheme.primary,
						style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
					val title = post.str("title")
					if (title.isNotBlank()) Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
					Body(post, 2)
					Text("↑ ${post.optInt("score")}     💬 ${post.optInt("replies")}", style = MaterialTheme.typography.labelMedium)
				}
			}
		}
	}
}
