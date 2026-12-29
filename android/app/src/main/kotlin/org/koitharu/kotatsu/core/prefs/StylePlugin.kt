package org.koitharu.kotatsu.core.prefs

import androidx.annotation.Keep
import org.json.JSONObject
import org.koitharu.kotatsu.home.ui.model.*

@Keep
enum class DockFinish { GLASS, SOLID }

/** A data-only extension. Each slot resolves independently and falls back to the user's preferences. */
data class NavigationOption(val label: String, val description: String, val defaultEnabled: Boolean)

data class StylePlugin(
	val id: String, val name: String, val geometry: UiPack, val dock: DockFinish, val grounded: Boolean,
	val scheme: ColorScheme?, val font: UiFont?, val icons: NavIconSet?,
	val panels: HomeBannerStyle?, val editorial: GetsuBannerStyle?, val shelf: ShelfStyle?,
	val motion: ListAnimStyle?, val coverTitle: Boolean?, val radius: Int, val tint: Float,
	val navigation: List<NavItem>? = null, val searchHeader: Boolean = false,
	val description: String = "", val startup: String = "NONE",
	val angularAreas: Set<String> = emptySet(),
	val navigationOption: NavigationOption? = null,
	val coverRadius: Int? = null,
	val tonalDock: Boolean = false,
	val exploreLayout: String = "INLINE",
	val joinedActions: Boolean = false,
	val outlinedFilters: Boolean = false,
	val hideSourcesHeader: Boolean = false,
) {
	companion object {
		fun parse(raw: String): StylePlugin {
			require(raw.length <= 16384)
			val o = JSONObject(raw)
			require(o.getInt("version") == 1)
			val id = o.getString("id")
			require(id.matches(Regex("[a-z][a-z0-9_.-]{2,63}")))
			val name = o.getString("name").trim()
			require(name.length in 1..40 && name.none { it.isISOControl() })
			fun <T> slot(key: String, parse: (String) -> T) = if (o.has(key)) parse(o.getString(key)) else null
			val banner = slot("banner", HomeBannerStyle::valueOf)
			val editorial = slot("editorialBanner", GetsuBannerStyle::valueOf)
			require(banner == null || editorial == null)
			val radius = o.optInt("radius", if (o.optString("geometry") == "GETSU") 4 else 24)
			require(radius in 0..36)
			val geometry = when (o.optString("shape")) {
				"ROUND" -> UiPack.ROUND
				"ANGULAR" -> UiPack.ANGULAR
				"" -> slot("geometry") { key ->
					when (key) {
						"YUGEN" -> UiPack.ROUND
						"GETSU" -> UiPack.ANGULAR
						else -> UiPack.valueOf(key)
					}
				} ?: if (radius <= 4) UiPack.ANGULAR else UiPack.ROUND
				else -> error("Unknown shape")
			}
			val navigation = if (o.has("navigation")) {
				val tabs = o.getJSONArray("navigation")
				require(tabs.length() in 2..4)
				List(tabs.length()) { NavItem.valueOf(tabs.getString(it)) }.also { items ->
					require(items.distinct().size == items.size && items.none { it == NavItem.SUGGESTIONS })
					require(items.any { it != NavItem.FEED && it != NavItem.UPDATED })
				}
			} else null
			val areas = setOf("settings", "reader", "player", "covers", "navigation", "details", "library")
			val shapes = if (o.has("shapes")) o.getJSONObject("shapes") else JSONObject()
			require(shapes.keys().asSequence().all { it in areas })
			val angularAreas = areas.filterTo(mutableSetOf()) { area ->
				when (shapes.optString(area, "")) {
					"ROUND" -> false
					"ANGULAR" -> true
					"" -> geometry == UiPack.ANGULAR
					else -> error("Unknown shape")
				}
			}
			val option = if (o.has("navigationOption")) {
				require(navigation != null)
				val value = o.getJSONObject("navigationOption")
				val label = value.getString("label").trim()
				require(label.length in 1..40 && label.none { it.isISOControl() })
				NavigationOption(label, value.optString("description").take(120), value.getBoolean("default"))
			} else null
			val header = o.optString("header", "ACTIONS")
			require(header == "SEARCH" || header == "ACTIONS")
			val grounded = o.optBoolean("grounded", geometry == UiPack.ANGULAR)
			require(geometry != UiPack.ANGULAR || grounded)
			val dock = DockFinish.valueOf(o.getString("dock"))
			require(!grounded || dock == DockFinish.SOLID)
			return StylePlugin(id, name, geometry, dock, grounded,
				slot("scheme", ColorScheme::valueOf), slot("font", UiFont::valueOf), slot("icons", NavIconSet::valueOf),
				banner, editorial, slot("shelf", ShelfStyle::valueOf), slot("motion", ListAnimStyle::valueOf),
				if (o.has("coverTitle")) o.getBoolean("coverTitle") else null,
				radius,
				o.optDouble("tint", 0.16).toFloat().also { require(it in 0f..0.35f) },
				navigation, header == "SEARCH", o.optString("description").take(120),
				o.optString("startup", "NONE").also { require(it in listOf("NONE", "MARK", "LUNAR")) }, angularAreas, option,
				if (o.has("coverRadius")) o.getInt("coverRadius").also { require(it in 0..32) }
				else if (header == "SEARCH") 12 else if (o.has("shelf")) radius.coerceAtMost(24) else null,
				o.optBoolean("tonalDock", header == "SEARCH"),
				o.optString("exploreLayout", if (header == "SEARCH") "SEARCH" else if (editorial != null) "STACKED" else "INLINE")
					.also { require(it in setOf("INLINE", "SEARCH", "STACKED")) },
				o.optBoolean("joinedActions", header == "SEARCH"),
				o.optBoolean("outlinedFilters", header == "SEARCH"),
				header == "SEARCH" && o.optBoolean("hideSourcesHeader", false))
		}
	}
}
