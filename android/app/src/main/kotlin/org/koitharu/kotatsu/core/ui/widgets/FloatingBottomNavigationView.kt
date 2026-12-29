package org.koitharu.kotatsu.core.ui.widgets
import org.koitharu.kotatsu.core.prefs.DockFinish
import org.koitharu.kotatsu.main.ui.nav.DockFrost

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import androidx.annotation.IdRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import org.koitharu.kotatsu.core.prefs.NavItem
import org.koitharu.kotatsu.home.ui.model.HomeMode
import org.koitharu.kotatsu.home.ui.model.StreamingKind
import org.koitharu.kotatsu.main.ui.nav.FloatingNavBar
import org.koitharu.kotatsu.main.ui.nav.FloatingNavBarColors
import org.koitharu.kotatsu.main.ui.nav.FloatingNavBarItem
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import com.google.android.material.R as materialR

/**
 * A SlidingBottomNavigationView whose visible face is rendered with Jetpack Compose as a
 * floating, pill-shaped toolbar (inspired by the Tomato app's HorizontalFloatingToolbar).
 *
 * It still owns the underlying NavigationBarView menu, so MainNavigationDelegate keeps
 * driving it through the standard menu / selectedItemId / listener APIs. The inherited
 * NavigationBarMenuView is hidden, and a ComposeView sibling renders the floating bar on top.
 */
class FloatingBottomNavigationView @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : SlidingBottomNavigationView(context, attrs) {

	private val composeItemsState = MutableStateFlow<List<FloatingNavBarItem>>(emptyList())
	internal val continueStyle = MutableStateFlow(org.koitharu.kotatsu.core.prefs.ContinueStyle.STANDARD)
	internal var openResume: ((org.koitharu.kotatsu.parsers.model.Manga, Long?) -> Unit)? = null
	internal var showResumeDetails: ((org.koitharu.kotatsu.parsers.model.Manga) -> Unit)? = null
	private val stripHidden = MutableStateFlow(false)
	private val revealStrip = Runnable { stripHidden.value = false }
	private var autoHide = false
	internal val tracksContinueScroll: Boolean
		get() = autoHide && isFloating && resumeTitle.value != null && isShown

	internal fun setContinueAutoHide(enabled: Boolean) {
		autoHide = enabled
		resetContinueStrip()
	}

	internal fun continueScrolling() {
		if (!tracksContinueScroll) return
		removeCallbacks(revealStrip)
		stripHidden.value = true
	}

	internal fun continueIdle() {
		if (!stripHidden.value) return
		removeCallbacks(revealStrip)
		postDelayed(revealStrip, 1500L)
	}

	private fun resetContinueStrip() {
		removeCallbacks(revealStrip)
		stripHidden.value = false
	}

	override fun onDetachedFromWindow() {
		resetContinueStrip()
		super.onDetachedFromWindow()
	}

	private val selectedIdState = MutableStateFlow(0)
	private val labeledState = MutableStateFlow(true)
	val dockBottomPixels = MutableStateFlow(0)
    internal val resumeTitle = MutableStateFlow<org.koitharu.kotatsu.main.ui.nav.DockResume?>(null)
    val dockCover = MutableStateFlow<String?>(null)
	private val navColorsState = MutableStateFlow(readNavColors())
	private val continueVisibleState = MutableStateFlow(false)
	private val continueEnabledState = MutableStateFlow(false)
	private val homeModeState = MutableStateFlow(HomeMode.MANGA)
	private val streamingKindState = MutableStateFlow(StreamingKind.ANIME)
	private val streamingDefaultState = MutableStateFlow<StreamingKind?>(null)
	private var modeSelectedListener: ((HomeMode) -> Unit)? = null
	private var streamingKindListener: ((StreamingKind) -> Unit)? = null
	private var continueClickListener: (() -> Unit)? = null
	private var continueLongClickListener: (() -> Unit)? = null
	private val sourceItems = mutableListOf<NavItem>()
	private val hiddenIds = mutableSetOf<Int>()
	private val exploreAsPost = MutableStateFlow(false)
	internal val blurCommunityContent: Boolean
		get() {
			val pack = org.koitharu.kotatsu.core.prefs.UiPackRuntime
			if (android.os.Build.VERSION.SDK_INT < 33 || !exploreAsPost.value || !pack.liveDockGlass) return false
			if (continueStyle.value.custom && !continueStyle.value.integrated && pack.dockStyle == org.koitharu.kotatsu.core.prefs.DockStyle.EDGE) return true
			if (continueStyle.value.custom && pack.dockStyle != org.koitharu.kotatsu.core.prefs.DockStyle.CLASSIC && resumeTitle.value != null && continueVisibleState.value && continueEnabledState.value) return false
			return when (pack.dockStyle) {
				// Sharp clips its own live backdrop. The Community shader fades into the feed.
				org.koitharu.kotatsu.core.prefs.DockStyle.EDGE_SHARP -> false
				org.koitharu.kotatsu.core.prefs.DockStyle.CLASSIC,
				org.koitharu.kotatsu.core.prefs.DockStyle.EDGE -> true
				else -> !stripHidden.value && continueEnabledState.value && continueVisibleState.value && resumeTitle.value != null
			}
		}
	var onExploreDestination: ((Boolean) -> Unit)? = null
	var onNewPost: (() -> Unit)? = null
	private val badgeCounts = mutableMapOf<Int, Int>()
	private val legacyBackground: Drawable = ColorDrawable(context.getThemeColor(materialR.attr.colorSurfaceContainer))
	private val legacyElevation = elevation
	// The legacy bar's items sit too close to its top edge. Nudging them down with translationY
	// (rather than padding) keeps the bar and the items themselves exactly the same size.
	private val legacyItemOffset = LEGACY_ITEM_OFFSET_DP * resources.displayMetrics.density
	private var useLegacyNavigation = false

	val isFloating: Boolean
		get() = !useLegacyNavigation

	private val composeView: ComposeView = ComposeView(context).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			// DropSauceTheme bakes in both the gflex variable font typography and the
			// activity's color scheme — gives the nav bar the same look as the rest of the app.
			org.koitharu.kotatsu.settings.compose.DropSauceTheme {
				val items by composeItemsState.collectAsState()
				val selectedId by selectedIdState.collectAsState()
				val labeled by labeledState.collectAsState()
				val navColors by navColorsState.collectAsState()
				val showContinue by continueVisibleState.collectAsState()
				val continueEnabled by continueEnabledState.collectAsState()
				val homeMode by homeModeState.collectAsState()
				val streamingKind by streamingKindState.collectAsState()
				val streamingDefault by streamingDefaultState.collectAsState()
				val pack = org.koitharu.kotatsu.core.prefs.UiPackRuntime
				val style = pack.dockStyle
				val inCommunity = exploreAsPost.collectAsState().value
				if (style != null && style != org.koitharu.kotatsu.core.prefs.DockStyle.CLASSIC) {
					org.koitharu.kotatsu.main.ui.nav.YugenDock(
						style, items, selectedId, inCommunity, navColors, pack.liveDockGlass,
						resumeTitle.collectAsState().value.takeIf { continueEnabled && showContinue },
						homeMode, streamingKind, streamingDefault,
						stripStyle = continueStyle.collectAsState().value,
						openItem = { item, chapter -> item.manga?.let { openResume?.invoke(it, chapter) } },
						itemDetails = { item -> item.manga?.let { showResumeDetails?.invoke(it) } },
						hideStrip = stripHidden.collectAsState().value,
						bottomPixels = dockBottomPixels.collectAsState().value,
						onSelect = { id ->
							when (id) {
								org.koitharu.kotatsu.R.id.nav_community -> if (inCommunity) onNewPost?.invoke() else onExploreDestination?.invoke(true)
								org.koitharu.kotatsu.R.id.nav_explore -> onExploreDestination?.invoke(false)
								else -> this@FloatingBottomNavigationView.selectedItemId = id
							}
						},
						onMode = { modeSelectedListener?.invoke(it) },
						onStreaming = { streamingKindListener?.invoke(it) },
						onContinue = { continueClickListener?.invoke() },
						onDetails = { continueLongClickListener?.invoke() },
					)
					return@DropSauceTheme
				}
                if (pack.grounded) {
                    org.koitharu.kotatsu.main.ui.nav.GetsuDock(items, selectedId,
                        resumeTitle.collectAsState().value?.title, dockBottomPixels.collectAsState().value,
                        hideStrip = stripHidden.collectAsState().value,
                        onSelect = { id -> this@FloatingBottomNavigationView.selectedItemId = id },
                        onResume = { continueClickListener?.invoke() },
                        onDetails = { continueLongClickListener?.invoke() })
                    return@DropSauceTheme
                }
				val inset = dockBottomPixels.collectAsState().value
				val bottom = with(androidx.compose.ui.platform.LocalDensity.current) { inset.toDp() }
				Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
					if (pack.liveDockGlass && !blurCommunityContent) DockFrost(.36f)
					FloatingNavBar(
						items = items,
						selectedId = selectedId,
						showLabels = labeled,
						colors = navColors,
                        liveGlass = pack.dockBlurEnabled && style == null && dockCover.collectAsState().value != null,
						onItemSelected = { id -> this@FloatingBottomNavigationView.selectedItemId = id },
						onItemReselected = { id ->
							val menuItem = menu.findItem(id) ?: return@FloatingNavBar
							reselectedListener?.invoke(menuItem)
						},
						modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp + bottom).wrapContentWidth(),
						showContinue = showContinue,
						postMode = inCommunity,
						onNewPost = { onNewPost?.invoke() },
						continueEnabled = continueEnabled,
						mode = homeMode,
						streamingKind = streamingKind,
						streamingDefault = streamingDefault,
						onModeSelected = { modeSelectedListener?.invoke(it) },
						onStreamingSelected = { streamingKindListener?.invoke(it) },
						onContinueClick = { continueClickListener?.invoke() },
						onContinueLongClick = { continueLongClickListener?.invoke() },
					)
				}
			}
		}
	}

	private var reselectedListener: ((android.view.MenuItem) -> Unit)? = null

	init {
		// The parent NavigationBarView paints a solid surface — clear it so the Compose pill floats.
		background = null
		elevation = 0f
		// The magnified drag pill and the mode fan draw outside the bar's own bounds.
		clipChildren = false
		clipToPadding = false
		composeView.clipChildren = false
		composeView.clipToPadding = false
		// Hide everything the parent NavigationBarView added (the native menu view) BEFORE
		// our composeView gets added — we can't reference BottomNavigationMenuView directly
		// because it's @RestrictTo(LIBRARY_GROUP), so we identify it by exclusion instead.
		hideNativeChildren()
        if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.grounded) minimumHeight = 0
		addView(
			composeView,
			ViewGroup.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT,
			),
		)
	}

	override val maxItemCountOverride: Int
		get() = MAX_RENDERED_ITEMS

	override fun setSelectedItemId(@IdRes itemId: Int) {
		resetContinueStrip()
		super.setSelectedItemId(itemId)
		selectedIdState.value = selectedItemId
	}

	override fun setOnItemReselectedListener(listener: OnItemReselectedListener?) {
		super.setOnItemReselectedListener(listener)
		reselectedListener = listener?.let { l -> { item -> l.onNavigationItemReselected(item) } }
	}

	/**
	 * Maximum number of items the floating bar will render. Extra items are dropped so the
	 * pill bar stays comfortable on phones — the rest remain accessible via overflow / settings.
	 */
	val maxRenderedItems: Int = MAX_RENDERED_ITEMS

	/**
	 * Set the list of nav items currently configured in settings. The bar renders up to
	 * [maxRenderedItems] of them, skipping any temporarily hidden via [setComposeItemVisibility].
	 */
	/** Re-read theme-dependent glass/editorial colours after the user switches Yugen or Getsu. */
	fun refreshVisualTheme() {
		navColorsState.value = readNavColors()
		org.koitharu.kotatsu.main.ui.nav.refreshDockGlass(this)
		requestApplyInsets()
	}

	fun setComposeItems(items: List<NavItem>) {
		sourceItems.clear()
		sourceItems.addAll(items)
		rebuildComposeItems()
	}

	fun setComposeLabeled(value: Boolean) {
		labeledState.value = value
	}

	/** Toggle the floating book button (continue reading and Manga | Novel) rendered next to the floating bar. */
	fun setContinueVisible(value: Boolean) {
		continueVisibleState.value = value
	}

	/** There is a title to resume, so the book menu offers "Continue". */
	fun setContinueEnabled(value: Boolean) {
		continueEnabledState.value = value
	}

	/** The Manga | Novel mode shown selected in the book menu. */
	fun setHomeMode(mode: HomeMode) {
		if (homeModeState.value != mode) resetContinueStrip()
		homeModeState.value = mode
	}

	fun setStreamingKind(kind: StreamingKind) {
		if (streamingKindState.value != kind) resetContinueStrip()
		streamingKindState.value = kind
	}

	/** The kind Streaming shows directly in the mode fan, or null to let the fan split it into Anime and TV & Movies. */
	fun setStreamingDefault(kind: StreamingKind?) {
		streamingDefaultState.value = kind
	}

	fun setOnStreamingKindSelectedListener(listener: ((StreamingKind) -> Unit)?) {
		streamingKindListener = listener
	}

	fun setOnHomeModeSelectedListener(listener: ((HomeMode) -> Unit)?) {
		modeSelectedListener = listener
	}

	fun setOnContinueClickListener(listener: (() -> Unit)?) {
		continueClickListener = listener
	}

	fun setOnContinueLongClickListener(listener: (() -> Unit)?) {
		continueLongClickListener = listener
	}

	fun setUseLegacyNavigation(value: Boolean) {
		if (useLegacyNavigation == value) return
		useLegacyNavigation = value
		updateNavigationMode()
	}

	fun setComposeBadge(@IdRes itemId: Int, count: Int) {
		if (count == 0) badgeCounts.remove(itemId) else badgeCounts[itemId] = count
		rebuildComposeItems()
	}

	fun setComposeItemVisibility(@IdRes itemId: Int, isVisible: Boolean) {
		if (isVisible) hiddenIds.remove(itemId) else hiddenIds.add(itemId)
		rebuildComposeItems()
	}

	fun setExploreAsPost(value: Boolean) {
		if (exploreAsPost.value != value) resetContinueStrip()
		exploreAsPost.value = value
	}

	private fun rebuildComposeItems() {
		val out = ArrayList<FloatingNavBarItem>(sourceItems.size.coerceAtMost(maxRenderedItems))
		for (item in sourceItems) {
			if (item.id in hiddenIds) continue
			out += FloatingNavBarItem(
				id = item.id,
				titleRes = item.title,
				icon = item.icon,
				badgeCount = badgeCounts[item.id] ?: 0,
			)
			if (out.size >= maxRenderedItems) break
		}
		composeItemsState.value = out
		selectedIdState.value = selectedItemId
	}

	private fun hideNativeChildren() {
		// composeView isn't in the tree yet when this is called from init, so every
		// existing child is from the NavigationBarView superclass and should be hidden.
		for (i in 0 until childCount) {
			val child = getChildAt(i)
			if (child !== composeView) {
				child.visibility = if (useLegacyNavigation) View.VISIBLE else View.GONE
				child.translationY = if (useLegacyNavigation) legacyItemOffset else 0f
			}
		}
	}

	private fun updateNavigationMode() {
		navColorsState.value = readNavColors()
		composeView.visibility = if (useLegacyNavigation) View.GONE else View.VISIBLE
		for (i in 0 until childCount) {
			val child = getChildAt(i)
			if (child !== composeView) {
				child.visibility = if (useLegacyNavigation) View.VISIBLE else View.GONE
				child.translationY = if (useLegacyNavigation) legacyItemOffset else 0f
			}
		}
		background = if (useLegacyNavigation) legacyBackground else null
		elevation = if (useLegacyNavigation) legacyElevation else 0f
	}

	private fun readNavColors(): FloatingNavBarColors {
		val pack = org.koitharu.kotatsu.core.prefs.UiPackRuntime
		return dockColors(context, if (pack.dockBlurEnabled) pack.dock else DockFinish.SOLID)
	}

	companion object {
		const val MAX_RENDERED_ITEMS = 5
		private const val LEGACY_ITEM_OFFSET_DP = 8f
	}
}

internal fun dockColors(context: android.content.Context, finish: DockFinish): FloatingNavBarColors {
	val fallbackContainer = context.getThemeColor(materialR.attr.colorSurfaceContainer)
		val primary = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
	val pack = org.koitharu.kotatsu.core.prefs.UiPackRuntime
	if (pack.tonalDock && finish == DockFinish.SOLID) {
		return FloatingNavBarColors(
			container = fallbackContainer,
			selectedContainer = context.getThemeColor(materialR.attr.colorPrimaryContainer),
			selectedContent = context.getThemeColor(materialR.attr.colorOnPrimaryContainer),
			unselectedContent = context.getThemeColor(materialR.attr.colorOnSurfaceVariant),
		)
	}
	val night = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
		android.content.res.Configuration.UI_MODE_NIGHT_YES
	val surface = if (night && pack.amoled) android.graphics.Color.BLACK else context.getThemeColor(materialR.attr.colorSurface)
	val base = when (finish) {
		DockFinish.SOLID -> surface
		DockFinish.GLASS -> androidx.core.graphics.ColorUtils.setAlphaComponent(
			surface, if (android.os.Build.VERSION.SDK_INT >= 31) 147 else 206,
		)
	}
	val opaque = androidx.core.graphics.ColorUtils.setAlphaComponent(base, 255)
	val ink = if (androidx.core.graphics.ColorUtils.calculateLuminance(opaque) > .4) android.graphics.Color.BLACK else android.graphics.Color.WHITE
	val low = androidx.core.graphics.ColorUtils.calculateContrast(primary, opaque) < 2.0
	return FloatingNavBarColors(
		container = base, selectedContainer = if (low) ink else primary,
		selectedContent = if (low) opaque else context.getThemeColor(materialR.attr.colorOnPrimary),
		unselectedContent = androidx.core.graphics.ColorUtils.blendARGB(ink, primary, .19f),
	)
}


// Compose feeds do not always participate in CoordinatorLayout nested scrolling.
@androidx.compose.runtime.Composable
internal fun ObserveContinueScroll(state: androidx.compose.foundation.lazy.LazyListState) {
	val root = androidx.compose.ui.platform.LocalView.current
	androidx.compose.runtime.DisposableEffect(root,state) {
		val dock = root.rootView.findViewById<FloatingBottomNavigationView>(org.koitharu.kotatsu.R.id.bottomNav)
		onDispose { dock?.continueIdle() }
	}
	androidx.compose.runtime.LaunchedEffect(root,state) {
		val dock = root.rootView.findViewById<FloatingBottomNavigationView>(org.koitharu.kotatsu.R.id.bottomNav)
			?: return@LaunchedEffect
		androidx.compose.runtime.snapshotFlow { state.isScrollInProgress }.collect { moving ->
			if (moving && root.isShown) dock.continueScrolling() else dock.continueIdle()
		}
	}
}
