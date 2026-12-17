package org.koitharu.kotatsu.core.prefs

import android.app.Activity
import org.koitharu.kotatsu.R

/**
 * In-memory copy of the UI pack choices, so code that has no injected [AppSettings] (NavItem.icon, list animations,
 * Compose shapes) can read them for free. Refreshed in BaseActivity.onCreate and whenever a pack setting changes.
 */
object UiPackRuntime {

	@Volatile var look: UiLook = UiLook.YUGEN; private set
	@Volatile var font: UiFont? = null; private set
	@Volatile var navIconSet: NavIconSet? = null; private set
	@Volatile var listAnimations: Boolean = true; private set
	@Volatile var listAnimStyle: ListAnimStyle = ListAnimStyle.RISE; private set
	@Volatile var performance: Boolean = false; private set
	@Volatile var startupAnimation: Boolean = true; private set

	/** Frosted glass on the reader bar and quick settings; off means plain black. */
	@Volatile var readerFrost: Boolean = true; private set

	val isGetsu get() = look == UiLook.GETSU

	fun refresh(settings: AppSettings) {
		look = settings.uiLook
		font = settings.uiFont ?: settings.uiPack.defaultFont
		navIconSet = settings.navIconSet
		performance = settings.isPerformanceMode
		readerFrost = settings.isReaderFrostEnabled
		listAnimations = settings.isListAnimations && !performance
		listAnimStyle = settings.listAnimStyle
		startupAnimation = settings.isStartupAnimation && !performance
	}

	/** Applies the pack's shapes and the chosen font on top of the colour scheme. Call from onCreate after the scheme. */
	fun applyTheme(activity: Activity, settings: AppSettings) {
		refresh(settings)
		activity.setTheme(look.styleRes)
		font?.let { activity.setTheme(it.styleRes) }
	}
}
