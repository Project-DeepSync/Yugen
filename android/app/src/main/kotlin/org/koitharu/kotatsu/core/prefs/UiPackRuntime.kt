package org.koitharu.kotatsu.core.prefs

import android.app.Activity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.koitharu.kotatsu.R

/**
 * In-memory copy of the UI pack choices, so code that has no injected [AppSettings] (NavItem.icon, list animations,
 * Compose shapes) can read them for free. Refreshed in BaseActivity.onCreate and whenever a pack setting changes.
 */
object UiPackRuntime {

	@Volatile var look: UiLook = UiLook.ROUND; private set
	@Volatile var font: UiFont? = null; private set
	@Volatile var navIconSet: NavIconSet? = null; private set
	@Volatile var listAnimations: Boolean = true; private set
	@Volatile var listAnimStyle: ListAnimStyle = ListAnimStyle.RISE; private set
	@Volatile var performance: Boolean = false; private set
	@Volatile var startupAnimation: Boolean = true; private set

	/** Frosted glass on the reader bar and quick settings; off means plain black. */
	@Volatile var readerFrost: Boolean = true; private set

	/** Top controls follow the dock's frosted glass. Only takes effect while the dock itself is frosted glass. */
	@Volatile var topFrost: Boolean = true; private set

	@Volatile var amoled = false; private set
	@Volatile var joinedActions = false; private set
	@Volatile var outlinedFilters = false; private set
	@Volatile var tonalDock = false; private set
	@Volatile var coverRadius: Int? = null; private set
	@Volatile var exploreLayout = "INLINE"; private set
	@Volatile var custom = false; private set
	@Volatile var homeCoverGradient = true; private set
	@Volatile var screenGradient = true; private set
	@Volatile var grounded = false; private set
	@Volatile var dockStyle: DockStyle? = null; private set
	var dockBlurEnabled by androidx.compose.runtime.mutableStateOf(true); private set
	var liveDockGlass by androidx.compose.runtime.mutableStateOf(false); private set
	@Volatile var dock = DockFinish.GLASS; private set
	@Volatile var radius = 24; private set
	@Volatile var tint = .16f; private set
	@Volatile private var angularAreas: Set<String> = emptySet()
	val angularSettings get() = "settings" in angularAreas
	val angularReader get() = "reader" in angularAreas
	val angularPlayer get() = "player" in angularAreas
	val angularCovers get() = "covers" in angularAreas
	val angularNavigation get() = "navigation" in angularAreas
	val angularDetails get() = "details" in angularAreas
	val angularLibrary get() = "library" in angularAreas

	/** True when the top controls should be drawn as blurred glass, exactly like the floating dock. */
	val topFrostActive get() = topFrost && !grounded && !angularNavigation && !performance && android.os.Build.VERSION.SDK_INT >= 31

	fun refresh(settings: AppSettings) {
		homeCoverGradient = settings.homeCoverGradientEnabled
		screenGradient = settings.screenGradientEnabled
		val style = settings.activeStyle
		joinedActions = style?.joinedActions == true
		outlinedFilters = style?.outlinedFilters == true
		tonalDock = style?.tonalDock == true
		coverRadius = style?.coverRadius
		exploreLayout = style?.exploreLayout ?: "INLINE"
		look = settings.uiLook
		angularAreas = settings.activeStyle?.angularAreas.orEmpty()
		amoled = settings.isAmoledTheme
		custom = settings.activeStyle?.let { !settings.isBundled(it) } == true
		grounded = settings.activeStyle?.grounded ?: angularNavigation
		dock = settings.dockFinish
		dockStyle = if (style?.id == "builtin.yugen") settings.dockStyle else null
		dockBlurEnabled = settings.isDockBlurEnabled
		liveDockGlass = dockStyle != null && dock == DockFinish.GLASS && dockBlurEnabled
		radius = settings.activeStyle?.radius ?: if (angularNavigation) 4 else 24
		tint = settings.activeStyle?.tint ?: .16f
		font = settings.uiFont
		navIconSet = settings.navIconSet
		performance = settings.isPerformanceMode
		readerFrost = settings.isReaderFrostEnabled
		topFrost = settings.isTopFrostEnabled
		listAnimations = settings.isListAnimations && !performance
		listAnimStyle = settings.listAnimStyle
		startupAnimation = settings.isStartupAnimation && !performance
	}

	/** Applies the pack's shapes and the chosen font on top of the colour scheme. Call from onCreate after the scheme. */
	fun applyTheme(activity: Activity, settings: AppSettings) {
		Components.load(activity)
		refresh(settings)
		activity.setTheme(look.styleRes)
		font?.let { activity.setTheme(it.styleRes) }
	}
}
