package org.koitharu.kotatsu.explore.ui.meta

import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.asImageBitmap
import org.koitharu.kotatsu.core.util.ext.findActivity
import androidx.compose.foundation.border
import org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularLibrary
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.viewinterop.AndroidView
import org.koitharu.kotatsu.core.ui.image.FaviconView
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.home.ui.model.HomeMetadata
import org.koitharu.kotatsu.parsers.model.MangaSource

/** One installed source in the feed pill's menu. */
class ExploreSourceEntry(val source: MangaSource, val title: String)

class ExploreHeaderActions(
	val onSelectTab: (Int) -> Unit,
	val onSelectFeed: (ExploreFeed) -> Unit,
	val onOpenSource: (ExploreSourceEntry) -> Unit,
	val onFilters: (org.koitharu.kotatsu.metadata.DiscoverFilters) -> Unit,
	val onOpenSettings: () -> Unit,
	val onSearch: () -> Unit,
	val onLanguageFilter: () -> Unit,
	val onTrackerLibrary: () -> Unit,
	val onOpenExtensionSettings: () -> Unit,
	val onDiscoverDefault: (Boolean) -> Unit,
	val onCatalogueDefault: (Boolean) -> Unit,
	val onCatalogueSources: (Set<String>) -> Unit,
	val onCatalogueFilters: (org.koitharu.kotatsu.explore.ui.catalogue.CatalogueFilters) -> Unit,
	val onCatalogueAutoplay: (String) -> Unit,
	val onNewFeedPost: () -> Unit = {},
	val onSetListView: (Boolean) -> Unit,
	val onAutoUpdateExtensions: (Boolean) -> Unit,
	val onHideLibrary: (Boolean) -> Unit,
	val onHideAdult: (Boolean) -> Unit,
	val onMetadataFromTracker: (Boolean) -> Unit,
	val onProvider: (HomeMetadata) -> Unit,
)

private val FEED_ICONS = mapOf(
	ExploreFeed.DISCOVER to R.drawable.ic_sparkles,
	ExploreFeed.TRENDING to R.drawable.ic_local_fire,
	ExploreFeed.POPULAR to R.drawable.ic_star_rate,
	ExploreFeed.UPCOMING to R.drawable.ic_arrow_forward,
)

/**
 * The top of Explore, one row: the feed pill (AniList feeds + installed sources), search, filters and quick
 * preferences. The app's settings gear lives inside the quick preferences sheet. The Sources / Discover
 * switch and the grid / list toggle are in the sheet too, so the content starts right below this row.
 * The app-wide search bar is hidden on this tab (see MainActivity.adjustAppbar); the search icon opens it.
 */
@Composable
fun ExploreHeader(
	communityHeader: org.koitharu.kotatsu.community.CommunityHeader,
	state: ExploreMetaState,
	tab: Int,
	sources: List<ExploreSourceEntry>,
	prefs: ExploreQuickPrefs,
	catalogueFilters: org.koitharu.kotatsu.explore.ui.catalogue.CatalogueFilters,
	actions: ExploreHeaderActions,
	actionBounds: android.graphics.Rect,
	brandBounds: android.graphics.Rect,
) {
	val left = (LocalContext.current.findActivity() as? org.koitharu.kotatsu.main.ui.MainActivity)?.settings?.profileLeft == true
	val layout = org.koitharu.kotatsu.core.prefs.UiPackRuntime.exploreLayout
	val simple = org.koitharu.kotatsu.core.prefs.UiPackRuntime.dockStyle != null
	var showFilters by remember { mutableStateOf(false) }
	var showCatalogueFilters by remember { mutableStateOf(false) }
	var showQuickPrefs by remember { mutableStateOf(false) }
	Column(
		// 6dp on top mirrors Home's header row, so the two tabs' headers sit at the same height
		modifier = Modifier.fillMaxWidth().padding(horizontal = if (simple) 16.dp else 8.dp, vertical = if (simple) 10.dp else 6.dp),
		verticalArrangement = Arrangement.spacedBy(12.dp),
	) {
		if (layout == "STACKED") FeedPill(brandBounds, state.feed, tab, sources, actions, if (tab == 3) communityHeader.threadBack else null, left, showQuickPrefs) { showQuickPrefs = true }
		Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
			if (layout != "STACKED") Box(Modifier.weight(1f)) { FeedPill(brandBounds, state.feed, tab, sources, actions, if (tab == 3) communityHeader.threadBack else null, left, showQuickPrefs) { showQuickPrefs = true } }
			Row(
				Modifier.height(44.dp).onGloballyPositioned {
					val box = it.boundsInRoot()
					actionBounds.set(box.left.toInt(), box.top.toInt(), box.right.toInt(), box.bottom.toInt())
				}.then(if (simple) Modifier else Modifier.headerPill().padding(horizontal = 5.dp)),
				verticalAlignment = Alignment.CenterVertically,
			) {
				if (tab == 3) {
					HeaderIcon(R.drawable.ic_search, "Search Community", actions.onSearch)
					androidx.compose.material3.BadgedBox(badge = {
						if (communityHeader.unread > 0) androidx.compose.material3.Badge { Text(communityHeader.unread.toString()) }
					}) {
						HeaderIcon(R.drawable.ic_notification, "Notifications") { communityHeader.alerts() }
					}
				} else if (layout != "SEARCH") HeaderIcon(R.drawable.ic_search, "Search", actions.onSearch)
				if (tab == 1 && state.isAvailable) {
					Box {
						HeaderIcon(R.drawable.ic_filter_funnel, "Filters") { showFilters = true }
						if (state.filters.activeCount() > 0) {
							Box(
								Modifier
									.align(Alignment.TopEnd)
									.padding(top = 8.dp, end = 8.dp)
									.size(9.dp)
									.clip(CircleShape)
									.background(MaterialTheme.colorScheme.primary),
							)
						}
					}
				}
				if (tab == 2) {
					Box {
						HeaderIcon(R.drawable.ic_filter_funnel, "Catalogue filters") { showCatalogueFilters = true }
						if (catalogueFilters.isActive) {
							Box(
								Modifier
									.align(Alignment.TopEnd)
									.padding(top = 8.dp, end = 8.dp)
									.size(9.dp)
									.clip(CircleShape)
									.background(MaterialTheme.colorScheme.primary),
							)
						}
					}
				}
				if (tab == 3 || left) {
					HeaderIcon(R.drawable.ic_settings, "App settings", actions.onOpenSettings)
				} else {
					val context = LocalContext.current
					val host = context.findActivity() as? org.koitharu.kotatsu.main.ui.MainActivity
					Box(Modifier.size(42.dp).clip(CircleShape).combinedClickable(
						onClick = { showQuickPrefs = true },
						onLongClickLabel = "Open profile",
						onLongClick = { org.koitharu.kotatsu.community.openProfile(context) },
					), contentAlignment = Alignment.Center) {
						org.koitharu.kotatsu.main.ui.topbar.ProfileMenuImage(
							host?.profileIcon?.collectAsState()?.value,
							1f,
							showQuickPrefs, Modifier.size(38.dp),
						)
					}
				}
			}
		}
	}
	if (showFilters) {
		FiltersSheet(
			mode = state.mode,
			tvMovies = state.tvMovies,
			provider = state.provider,
			current = state.filters,
			adultAllowed = prefs.adultAllowed,
			onApply = {
				showFilters = false
				actions.onFilters(it)
			},
			onDismiss = { showFilters = false },
		)
	}
	if (showCatalogueFilters) {
		org.koitharu.kotatsu.explore.ui.catalogue.CatalogueFiltersSheet(
			mode = state.mode,
			tvMovies = state.tvMovies,
			current = catalogueFilters,
			adultAllowed = prefs.adultAllowed,
			onApply = {
				showCatalogueFilters = false
				actions.onCatalogueFilters(it)
			},
			onDismiss = { showCatalogueFilters = false },
		)
	}
	if (showQuickPrefs) {
		QuickPrefsSheet(
			prefs = prefs,
			sources = sources,
			tab = tab,
			discoverLabel = discoverTabLabel(state.provider),
			isListView = state.isListView,
			actions = actions,
			onDismiss = { showQuickPrefs = false },
		)
	}
}

@Composable
private fun Modifier.headerPill(): Modifier {
	val colors = MaterialTheme.colorScheme
	val pack = org.koitharu.kotatsu.core.prefs.UiPackRuntime
	val shape = RoundedCornerShape(pack.radius.dp)
	if (pack.exploreLayout == "SEARCH") return clip(shape).background(colors.surfaceContainer)
	if (angularLibrary) {
		val stroke = if (angularLibrary) colors.primary.copy(alpha = .3f) else colors.onSurface.copy(alpha = .15f)
		return clip(shape).background(colors.surfaceContainer).border(1.dp, stroke, shape)
	}
	val context = LocalContext.current
	val pill = remember(context, org.koitharu.kotatsu.core.prefs.UiPackRuntime.topFrostActive) { org.koitharu.kotatsu.core.ui.widgets.topControlTint(context) }
	return clip(shape).drawBehind {
		pill.setBounds(0, 0, size.width.toInt(), size.height.toInt())
		pill.draw(drawContext.canvas.nativeCanvas)
	}
}

@Composable
private fun HeaderIcon(icon: Int, description: String, onClick: () -> Unit) {
	IconButton(onClick = onClick, modifier = Modifier.size(42.dp)) {
		Icon(
			painter = painterResource(icon),
			contentDescription = description,
			tint = MaterialTheme.colorScheme.primary,
			modifier = Modifier.size(21.dp),
		)
	}
}

// ---- feed pill + menu ---------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedPill(bounds: android.graphics.Rect, feed: ExploreFeed, tab: Int, sources: List<ExploreSourceEntry>, actions: ExploreHeaderActions, threadBack: (() -> Unit)?, left: Boolean, open: Boolean, preferences: () -> Unit) {
	val profileContext = LocalContext.current
	val openProfile: () -> Unit = { org.koitharu.kotatsu.community.openProfile(profileContext) }
	val bareAvatar = angularLibrary && threadBack == null && (tab == 3 || left)
	val brandLabel = if (threadBack == null) "Open profile" else null
	var expanded by remember { mutableStateOf(false) }
	Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
		Box(Modifier.size(44.dp).onGloballyPositioned {
			val b = it.boundsInRoot()
			bounds.set(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
		}.then(if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.dockStyle == null && !bareAvatar) Modifier.headerPill() else Modifier).combinedClickable(
			onClick = threadBack ?: if (tab == 3) openProfile else if (left) preferences else actions.onOpenSettings,
			onLongClick = if (left && tab != 3) openProfile else null,
		), contentAlignment = Alignment.Center) {
			if (tab != 3 && left) {
				val host = profileContext.findActivity() as? org.koitharu.kotatsu.main.ui.MainActivity
				org.koitharu.kotatsu.main.ui.topbar.ProfileMenuImage(host?.profileIcon?.collectAsState()?.value, 0f, open, Modifier.size(38.dp))
			} else if (tab != 3) {
				Icon(painterResource(R.drawable.ic_settings), "App settings", Modifier.size(21.dp), tint = MaterialTheme.colorScheme.primary)
			} else {
				val progress = androidx.compose.animation.core.animateFloatAsState(
					targetValue = if (threadBack != null) 1f else 0f,
					animationSpec = androidx.compose.animation.core.tween(300),
					label = "Community back",
				)
				val host = profileContext.findActivity() as? org.koitharu.kotatsu.main.ui.MainActivity
				val photo = host?.profileIcon?.collectAsState()?.value
				if (photo != null) androidx.compose.foundation.Image(
					photo.asImageBitmap(), brandLabel,
					Modifier.size(38.dp).clip(androidx.compose.foundation.shape.CircleShape).graphicsLayer {
						alpha = 1f - (progress.value * 1.7f).coerceAtMost(1f)
					}, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
				) else Icon(
					painterResource(if (angularLibrary) R.drawable.ic_getsu_crest else R.drawable.ic_yugen_logo_header),
					contentDescription = brandLabel,
					tint = MaterialTheme.colorScheme.primary,
					modifier = Modifier.size(22.dp).graphicsLayer {
						val exit = (progress.value * 1.7f).coerceAtMost(1f)
						alpha = 1f - exit
						rotationZ = -45f * exit
						scaleX = 1f - .35f * exit
						scaleY = scaleX
					},
				)
				Icon(
					painterResource(R.drawable.ic_arrow_back),
					contentDescription = if (threadBack != null) "Back" else null,
					tint = MaterialTheme.colorScheme.primary,
					modifier = Modifier.size(23.dp).graphicsLayer {
						val enter = ((progress.value - .25f) / .75f).coerceIn(0f, 1f)
						alpha = enter
						rotationZ = 45f * (1f - enter)
						scaleX = .65f + .35f * enter
						scaleY = scaleX
					},
				)
			}
		}
		Surface(
			onClick = { expanded = true },
			modifier = if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.dockStyle != null) Modifier else Modifier.headerPill(),
			shape = RoundedCornerShape(if (angularLibrary) 4.dp else 22.dp),
			color = Color.Transparent,
			contentColor = MaterialTheme.colorScheme.primary,
		) {
			Row(
				Modifier.height(44.dp).padding(horizontal = if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.dockStyle != null) 3.dp else 14.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(6.dp),
			) {
				Text(
					text = (when (tab) { 1 -> when (feed) { ExploreFeed.TRENDING -> "Trending"; ExploreFeed.POPULAR -> "Popular"; else -> feed.label }; 2 -> "Catalogue"; 3 -> "Community"; else -> "Sources" }).uppercase(),
					modifier = Modifier.weight(1f, fill = false),
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
					fontSize = 14.sp,
					style = MaterialTheme.typography.labelLarge,
					fontWeight = FontWeight.Bold,
					letterSpacing = 0.1.sp,
					color = MaterialTheme.colorScheme.primary,
				)
				val angle by androidx.compose.animation.core.animateFloatAsState(
					if (expanded) 180f else 0f, label = "Feed selector",
				)
				Icon(
					painter = painterResource(R.drawable.ic_expand_more),
					contentDescription = null,
					tint = MaterialTheme.colorScheme.primary,
					modifier = Modifier.size(16.dp).rotate(angle),
				)
			}
		}
		if (expanded) FeedSelector(feed, tab, sources, actions, dismiss = { expanded = false })
	}
}

// SEARCH plugins can move the source controls into a sheet without reserving a header row.
@Composable
internal fun SourcesMenu(
	state: ExploreMetaState,
	sources: List<ExploreSourceEntry>,
	prefs: ExploreQuickPrefs,
	actions: ExploreHeaderActions,
	onDismiss: () -> Unit,
) {
	var preferences by remember { mutableStateOf(false) }
	if (preferences) {
		QuickPrefsSheet(prefs, sources, 0, discoverTabLabel(state.provider), state.isListView, actions, onDismiss)
	} else {
		FeedSelector(state.feed, 0, sources, actions, onDismiss, preferences = { preferences = true })
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedSelector(
	feed: ExploreFeed,
	tab: Int,
	sources: List<ExploreSourceEntry>,
	actions: ExploreHeaderActions,
	dismiss: () -> Unit,
	preferences: (() -> Unit)? = null,
) {
	val colors = MaterialTheme.colorScheme
	ModalBottomSheet(
		onDismissRequest = dismiss,
		sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
		shape = if (angularLibrary) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
		containerColor = colors.surface,
		contentColor = colors.onSurface,
	) {
		LazyColumn(
			Modifier.fillMaxWidth().padding(horizontal = 16.dp),
			contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 28.dp),
		) {
			item {
				Text("Explore", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
					modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
				if (preferences != null) {
					androidx.compose.material3.TextButton(onClick = preferences) {
						Icon(painterResource(R.drawable.ic_tune), null, Modifier.size(20.dp))
						Text("Quick preferences", Modifier.padding(start = 8.dp))
					}
				}
				MenuHeader("Tracker feeds")
			}
			items(ExploreFeed.entries.size) { index ->
				val option = ExploreFeed.entries[index]
				PickerRow(index, ExploreFeed.entries.size) {
					FeedRow(FEED_ICONS.getValue(option), option.label, option.subtitle, tab == 1 && option == feed) {
						dismiss()
						actions.onSelectFeed(option)
					}
				}
			}
			item {
				MenuHeader("Community")
				PickerRow(0, 1) {
					FeedRow(R.drawable.ic_novel_comments, "Community", "Posts, discussions, reviews & quote cards", tab == 3) {
						dismiss()
						actions.onSelectTab(3)
					}
				}
			}
			if (sources.isNotEmpty()) {
				item { MenuHeader("Installed sources (${sources.size})") }
				items(sources.size) { index ->
					val entry = sources[index]
					PickerRow(index, sources.size) {
						SourceRow(entry) {
							dismiss()
							actions.onOpenSource(entry)
						}
					}
				}
			}
		}
	}
}

@Composable
internal fun PickerRow(index: Int, count: Int, content: @Composable () -> Unit) {
	val radius = if (angularLibrary) 0.dp else 22.dp
	val top = if (index == 0) radius else 0.dp
	val bottom = if (index == count - 1) radius else 0.dp
	val ink = MaterialTheme.colorScheme.onSurface
	Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom)).background(ink.copy(alpha = .05f))) {
		if (index > 0) HorizontalDivider(Modifier.padding(start = 70.dp, end = 16.dp), color = ink.copy(alpha = .07f))
		content()
	}
}

@Composable
internal fun MenuHeader(text: String) {
	Text(
		text.uppercase(),
		style = MaterialTheme.typography.labelSmall,
		fontWeight = FontWeight.Bold,
		letterSpacing = 1.sp,
		color = MaterialTheme.colorScheme.onSurfaceVariant,
		modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 8.dp),
	)
}

@Composable
internal fun FeedRow(icon: Int, title: String, subtitle: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
	Row(
		Modifier
			.fillMaxWidth()
			.background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = .06f) else Color.Transparent)
			.graphicsLayer { alpha = if (enabled) 1f else .38f }
			.clickable(enabled = enabled, onClick = onClick)
			.padding(horizontal = 16.dp, vertical = 12.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(14.dp),
	) {
		Box(
			Modifier.size(40.dp).clip(RoundedCornerShape(if (angularLibrary) 0.dp else 12.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f)),
			contentAlignment = Alignment.Center,
		) {
			Icon(
				painter = org.koitharu.kotatsu.main.ui.nav.rememberAnyDrawablePainter(icon),
				contentDescription = null,
				tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
				modifier = Modifier.size(18.dp),
			)
		}
		Column(Modifier.weight(1f)) {
			Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
			Text(
				subtitle,
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
			)
		}
		if (selected) {
			Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
		}
	}
}

@Composable
private fun SourceRow(entry: ExploreSourceEntry, onClick: () -> Unit) {
	Row(
		Modifier
			.fillMaxWidth()
			.height(60.dp)
			.clickable(onClick = onClick)
			.padding(horizontal = 16.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(14.dp),
	) {
		AndroidView(
			factory = { FaviconView(it) },
			modifier = Modifier.size(40.dp).clip(RoundedCornerShape(if (angularLibrary) 0.dp else 12.dp))
				.background(MaterialTheme.colorScheme.onSurface.copy(alpha = .08f)).padding(5.dp),
			update = { icon ->
				if (icon.tag != entry.source) {
					icon.tag = entry.source
					icon.setImageAsync(entry.source)
				}
			},
		)
		Text(
			entry.title,
			style = MaterialTheme.typography.titleSmall,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.weight(1f),
		)
	}
}

// ---- Sources / Discover label ---------------------------------------------------------------------------

private fun discoverTabLabel(provider: HomeMetadata) = when (provider) {
	HomeMetadata.ANILIST -> "AniList feed"
	HomeMetadata.MAL -> "MyAnimeList feed"
	HomeMetadata.MANGABAKA -> "MangaBaka feed"
	HomeMetadata.SIMKL -> "Simkl feed"
	HomeMetadata.SOURCES -> "Discover"
}

// ---- quick preferences ---------------------------------------------------------------------------------

/**
 * Explore's quick preferences. Every switch here is a real app setting (so changing it here changes it in
 * Settings too); the full Settings screen is one tap away at the bottom.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun QuickPrefsSheet(
	prefs: ExploreQuickPrefs,
	sources: List<ExploreSourceEntry>,
	tab: Int,
	discoverLabel: String,
	isListView: Boolean,
	actions: ExploreHeaderActions,
	onDismiss: () -> Unit,
) {
	ModalBottomSheet(
		onDismissRequest = onDismiss,
		sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
		shape = if (angularLibrary) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
		containerColor = MaterialTheme.colorScheme.surface,
	) {
		Column(
			modifier = Modifier
				.verticalScroll(rememberScrollState())
				.padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp),
		) {
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				Icon(painterResource(R.drawable.ic_tune), null, tint = MaterialTheme.colorScheme.primary)
				Text("Quick preferences", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
			}

			var section by remember { mutableStateOf(0) }
			org.koitharu.kotatsu.settings.compose.PreferenceDeck(
				listOf(R.drawable.ic_grid to "Explore", R.drawable.ic_bookmark to "Library", R.drawable.ic_tune to "Sources"),
				section, { section = it },
			)
			androidx.compose.animation.AnimatedContent(targetState = section, label = "Preferences") { current ->
				Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
					when (current) {
						0 -> {
			PrefLabel("Explore shows")
			FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				FilterChip(
					shape = RoundedCornerShape(if (angularLibrary) 3.dp else 18.dp),
					selected = tab == 0,
					onClick = {
						actions.onSelectTab(0)
						actions.onDiscoverDefault(false)
					},
					label = { Text("Sources") },
					leadingIcon = { Icon(painterResource(R.drawable.ic_explore_normal), null, Modifier.size(18.dp)) },
				)
				FilterChip(
					shape = RoundedCornerShape(if (angularLibrary) 3.dp else 18.dp),
					selected = tab == 1,
					onClick = {
						actions.onSelectTab(1)
						actions.onDiscoverDefault(true)
					},
					label = { Text(discoverLabel) },
					leadingIcon = { Icon(painterResource(R.drawable.ic_sparkles), null, Modifier.size(18.dp)) },
				)
				FilterChip(
					shape = RoundedCornerShape(if (angularLibrary) 3.dp else 18.dp),
					selected = tab == 2,
					onClick = {
						actions.onSelectTab(2)
						actions.onCatalogueDefault(true)
					},
					label = { Text("Catalogue") },
					leadingIcon = { Icon(painterResource(R.drawable.ic_play_circle), null, Modifier.size(18.dp)) },
				)
			}
			Text(
				"What Explore opens on, and what it shows right now",
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
			)

			if (tab == 2) {
				PrefLabel("Catalogue sources")
				FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					FilterChip(
						shape = RoundedCornerShape(if (angularLibrary) 3.dp else 18.dp),
						selected = prefs.catalogueSources.isEmpty(),
						onClick = { actions.onCatalogueSources(emptySet()) },
						label = { Text("Auto") },
					)
					sources.forEach { entry ->
						val name = entry.source.name
						FilterChip(
							shape = RoundedCornerShape(if (angularLibrary) 3.dp else 18.dp),
							selected = name in prefs.catalogueSources,
							onClick = {
								val next = if (name in prefs.catalogueSources) prefs.catalogueSources - name else prefs.catalogueSources + name
								actions.onCatalogueSources(next)
							},
							label = { Text(entry.title) },
						)
					}
				}
				Text(
					"Auto uses the first few installed sources; pick some to build the feed from only those",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
				PrefLabel("Preview autoplay")
				FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					listOf(
						"wifi" to "Wi-Fi only",
						"always" to "Always",
						"off" to "Off",
					).forEach { (value, label) ->
						FilterChip(
							shape = RoundedCornerShape(if (angularLibrary) 3.dp else 18.dp),
							selected = prefs.catalogueAutoplay == value,
							onClick = { actions.onCatalogueAutoplay(value) },
							label = { Text(label) },
						)
					}
				}
				Text(
					"Plays a muted clip of the card in the middle of the screen",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
			}

			PrefLabel("Layout")
			FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				FilterChip(
					shape = RoundedCornerShape(if (angularLibrary) 3.dp else 18.dp),
					selected = !isListView,
					onClick = { actions.onSetListView(false) },
					label = { Text("Grid") },
					leadingIcon = { Icon(painterResource(R.drawable.ic_grid), null, Modifier.size(18.dp)) },
				)
				FilterChip(
					shape = RoundedCornerShape(if (angularLibrary) 3.dp else 18.dp),
					selected = isListView,
					onClick = { actions.onSetListView(true) },
					label = { Text("List") },
					leadingIcon = { Icon(painterResource(R.drawable.ic_list), null, Modifier.size(18.dp)) },
				)
			}


						}
						1 -> {
			OutlinedButton(
				onClick = { onDismiss(); actions.onTrackerLibrary() },
				shape = RoundedCornerShape(if (angularLibrary) 4.dp else 24.dp),
				modifier = Modifier.fillMaxWidth(),
			) { Text("Import from trackers") }

			if (prefs.providers.isNotEmpty()) {
				PrefLabel("Metadata provider")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					prefs.providers.forEach { provider ->
						FilterChip(
							shape = RoundedCornerShape(if (angularLibrary) 3.dp else 18.dp),
							selected = provider == prefs.provider,
							onClick = { actions.onProvider(provider) },
							label = { Text(providerName(provider)) },
						)
					}
				}
			}

			PrefSwitchRow(
				icon = R.drawable.ic_bookmark,
				title = "Covers and info from tracker",
				subtitle = "Title pages open straight from tracker data; the source loads after",
				checked = prefs.metadataFromTracker,
				onChange = actions.onMetadataFromTracker,
			)
			PrefSwitchRow(
				icon = R.drawable.ic_visibility_off,
				title = "Hide library titles",
				subtitle = if (prefs.hideLibrary) "${prefs.hiddenCount} hidden in Discover" else "Applies to Discover, Catalogue, source lists and search",
				checked = prefs.hideLibrary,
				onChange = actions.onHideLibrary,
			)
			PrefSwitchRow(
				icon = R.drawable.ic_eye_off,
				title = "Hide adult titles",
				subtitle = "Keeps 18+ titles out of Home and Discover",
				checked = prefs.hideAdult,
				onChange = actions.onHideAdult,
			)

						}
						else -> {
			PrefSwitchRow(
				icon = R.drawable.ic_sync,
				title = "Auto-update extensions",
				subtitle = "Fetch the latest extension builds in the background",
				checked = prefs.autoUpdateExtensions,
				onChange = actions.onAutoUpdateExtensions,
			)

			Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
				OutlinedButton(
					onClick = {
						onDismiss()
						actions.onOpenExtensionSettings()
					},
					modifier = Modifier.weight(1f),
				) { Text("Extension settings") }
				if (tab == 0) {
					OutlinedButton(
						onClick = {
							onDismiss()
							actions.onLanguageFilter()
						},
						modifier = Modifier.weight(1f),
					) { Text("Language filter") }
				}
			}
						}
					}
				}
			}
		}
	}
}

@Composable
private fun PrefLabel(text: String) {
	org.koitharu.kotatsu.settings.compose.SettingsSectionName(text, Modifier.padding(top = 4.dp))
}

@Composable
private fun PrefSwitchRow(icon: Int, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
	org.koitharu.kotatsu.settings.compose.SettingsGroup {
        item { position ->
            org.koitharu.kotatsu.settings.compose.SwitchSettingsItem(
                icon = icon, title = title, subtitle = subtitle, checked = checked,
                onCheckedChange = onChange, shape = position.shape,
            )
        }
    }
}

internal fun providerName(provider: HomeMetadata) = when (provider) {
	HomeMetadata.ANILIST -> "AniList"
	HomeMetadata.MAL -> "MyAnimeList"
	HomeMetadata.MANGABAKA -> "MangaBaka"
	HomeMetadata.SIMKL -> "Simkl"
	HomeMetadata.SOURCES -> "Sources"
}
