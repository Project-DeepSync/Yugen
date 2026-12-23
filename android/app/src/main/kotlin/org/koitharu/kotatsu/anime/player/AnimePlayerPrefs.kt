package org.koitharu.kotatsu.anime.player

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import androidx.annotation.DrawableRes
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import androidx.preference.PreferenceManager

/**
 * Settings > Player. Stored in the same default SharedPreferences file as the rest of the app settings,
 * so the Compose settings screen can bind to the keys with rememberBooleanPref / rememberStringPref.
 */
object AnimePlayerPrefs {

	/** Skip the YouTube-style watch page: episodes open straight in fullscreen landscape. */
	const val KEY_DIRECT_LANDSCAPE = "anime_player_direct_landscape"

	/** Pick the stream (server / quality) automatically instead of asking for every episode. */
	const val KEY_AUTO_PICK = "anime_player_auto_pick"

	/** One of [QUALITY_VALUES]. */
	const val KEY_PREFERRED_QUALITY = "anime_player_preferred_quality"

	const val KEY_AUTOPLAY_NEXT = "anime_player_autoplay_next"
	const val KEY_TOP_ACTIONS = "anime_player_top_actions"
	const val KEY_BOTTOM_ACTIONS = "anime_player_bottom_actions"

	data class ControlAction(val key: String, val title: String, @DrawableRes val icon: Int)
	val TOP_ACTIONS = listOf(
		ControlAction("back", "Back", org.koitharu.kotatsu.R.drawable.ic_ap_back),
		ControlAction("title", "Title and episode", org.koitharu.kotatsu.R.drawable.ic_ap_episodes),
		ControlAction("subtitles", "Subtitles", org.koitharu.kotatsu.R.drawable.ic_ap_subtitles),
		ControlAction("audio", "Audio track", org.koitharu.kotatsu.R.drawable.ic_ap_audio),
		ControlAction("quality", "Quality", org.koitharu.kotatsu.R.drawable.ic_ap_aspect),
		ControlAction("more", "More", org.koitharu.kotatsu.R.drawable.ic_ap_more),
	)
	val BOTTOM_ACTIONS = listOf(
		ControlAction("lock", "Lock", org.koitharu.kotatsu.R.drawable.ic_ap_lock),
		ControlAction("rotate", "Rotate", org.koitharu.kotatsu.R.drawable.ic_ap_rotate),
		ControlAction("speed", "Speed", org.koitharu.kotatsu.R.drawable.ic_ap_speed),
		ControlAction("pip", "Picture in picture", org.koitharu.kotatsu.R.drawable.ic_ap_pip),
		ControlAction("aspect", "Aspect ratio", org.koitharu.kotatsu.R.drawable.ic_ap_aspect),
		ControlAction("exit", "Exit fullscreen", org.koitharu.kotatsu.R.drawable.ic_ap_fullscreen_exit),
	)
	private val extras = listOf(
		ControlAction("prev","Previous episode",org.koitharu.kotatsu.R.drawable.ic_ap_prev),
		ControlAction("next","Next episode",org.koitharu.kotatsu.R.drawable.ic_ap_next),
		ControlAction("episodes","Episodes",org.koitharu.kotatsu.R.drawable.ic_ap_grid),
		ControlAction("outro","Outro",org.koitharu.kotatsu.R.drawable.ic_ap_forward),
	)
	fun barKey(style:String,key:String) = if(style==STYLE_YUGEN) key else key+"_"+style
	fun actions(style:String,top:Boolean):List<ControlAction> {
		val lookup = (TOP_ACTIONS+BOTTOM_ACTIONS+extras).associateBy { it.key }
		val keys = when(style) {
			STYLE_KOTOTORO -> if(top) "back title subtitles audio more" else "prev next episodes speed outro lock rotate"
			STYLE_MODERN -> if(top) "title back" else "speed episodes subtitles next more"
			STYLE_GETSU -> if(top) "back title quality subtitles audio more" else "prev next episodes speed aspect lock rotate"
			else -> return if(top) TOP_ACTIONS else BOTTOM_ACTIONS
		}
		return keys.split(" ").map { lookup.getValue(it) }
	}
	fun savedBar(context:Context,style:String,top:Boolean):List<String> {
		val options=actions(style,top)
		return controlOrder(context,barKey(style,if(top) KEY_TOP_ACTIONS else KEY_BOTTOM_ACTIONS),options,options.map{it.key})
	}
	val DEFAULT_TOP_ACTIONS = TOP_ACTIONS.map { it.key }
	fun rightGroupStart(order: List<String>): Int {
		val right = setOf("pip", "aspect", "exit")
		val count = order.count { it in right }
		return if (count == 0) -1 else order.size - count
	}

	val DEFAULT_BOTTOM_ACTIONS = BOTTOM_ACTIONS.map { it.key }

	fun controlOrder(encoded: String, actions: List<ControlAction>, default: List<String>): List<String> {
		if (encoded.isEmpty()) return emptyList()
		val valid = actions.map { it.key }.toSet()
		val stored = encoded.split('|').filter { it in valid }.distinct()
		return stored.ifEmpty { default }
	}

	fun controlOrder(context: Context, key: String, actions: List<ControlAction>, default: List<String>) =
		controlOrder(value(context, key, default.joinToString("|")), actions, default)

	/** Length of the skip pill ("+85 s"), in seconds. */
	const val KEY_START_SPEED = "player_start_speed"
	const val KEY_RESIZE = "player_start_resize"
	const val KEY_HIDE_DELAY = "player_controls_delay"
	const val KEY_AUTO_SKIP = "player_auto_skip"
	const val KEY_AUTO_PIP = "player_auto_pip"
	const val KEY_CENTER = "player_center_pause"
	const val KEY_HORIZONTAL = "player_swipe_seek"
	const val KEY_BUFFER = "player_buffer"
	const val KEY_BACK_BUFFER = "player_back_buffer"
	const val KEY_SUB_LANG = "player_text_language"
	const val KEY_SUB_LANG2 = "player_text_language_secondary"
	const val KEY_SUB_MODE = "player_text_mode"
	const val KEY_MOBILE = "player_mobile_quality"
	const val KEY_VOLUME_BOOST = "player_volume_boost"
	const val KEY_SURROUND = "player_surround"
	const val KEY_SKIP_FILLER = "player_skip_filler"
	const val KEY_STILL_ASK = "player_still_watching"
	const val KEY_SHOW_QUALITY = "player_show_quality"
	const val KEY_SHOW_COMMENTS = "anime_player_show_comments"
	const val KEY_SHOW_NOTES = "anime_player_show_notes"
	fun value(context: Context, key: String, fallback: String) = prefs(context).getString(key, fallback) ?: fallback
	fun enabled(context: Context, key: String, fallback: Boolean) = prefs(context).getBoolean(key, fallback)
	fun setValue(context: Context, key: String, value: String) { prefs(context).edit().putString(key, value).apply() }
	fun setEnabled(context: Context, key: String, value: Boolean) { prefs(context).edit().putBoolean(key, value).apply() }

	const val KEY_HOLD = "player_hold_speed"
	const val KEY_TAP = "player_double_tap"
	fun hold(context: Context) = prefs(context).getString(KEY_HOLD, "2")?.toFloatOrNull() ?: 2f
	fun tap(context: Context) = prefs(context).getString(KEY_TAP, "10")?.toLongOrNull() ?: 10L
	const val KEY_SKIP_SECONDS = "anime_player_skip_seconds"

	/** Swipe up / down on the right half for volume and on the left half for brightness. */
	const val KEY_SWIPE_GESTURES = "anime_player_swipe_gestures"

	/** Show a "Skip Opening" pill while an opening / ending / recap is playing (AniSkip timestamps). */
	const val KEY_SKIP_PROMPT = "anime_player_skip_prompt"

	/** Which control layout the built-in player draws; one of [STYLE_VALUES]. */
	val playerStyleKey: String
		get() = if (defaultStyle == STYLE_GETSU) "anime_player_style_getsu" else "anime_player_style"

	/** Yugen's own layout: big centre transport, skip pill, lock / rotate / speed row. The default. */
	const val STYLE_YUGEN = "yugen"

	/** Kototoro's layout: title bar on top, play + seek bar + time and a row of small pills underneath. */
	const val STYLE_KOTOTORO = "kototoro"

	/** Simple modern layout: back 10 s / play / forward 10 s in the centre, a red seek bar, captioned actions below. */
	const val STYLE_MODERN = "modern"

	const val STYLE_GETSU = "getsu"
	val STYLE_VALUES = listOf(STYLE_YUGEN, STYLE_KOTOTORO, STYLE_MODERN, STYLE_GETSU)
	val defaultStyle: String
		get() = if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularPlayer) STYLE_GETSU else STYLE_YUGEN

	// Subtitle look, applied to the player's subtitle view; each holds one of the keys in [SUBTITLE_FONTS] etc.
	const val KEY_SUB_FONT = "anime_player_sub_font"
	const val KEY_SUB_SIZE = "anime_player_sub_size"
	const val KEY_SUB_COLOR = "anime_player_sub_color"
	const val KEY_SUB_EDGE = "anime_player_sub_edge"
	const val KEY_SUB_BACKGROUND = "anime_player_sub_background"
	const val KEY_SUB_POSITION = "anime_player_sub_position"

	const val QUALITY_BEST = "best"
	const val QUALITY_LOWEST = "lowest"
	val QUALITY_VALUES = listOf(QUALITY_BEST, "1080", "720", "480", "360", QUALITY_LOWEST)
	val SKIP_VALUES = listOf("30", "60", "85", "90")

	/** (key, label) pairs. */
	val SUBTITLE_FONTS = listOf(
		"sans" to "Sans-serif", "sans_medium" to "Sans-serif medium", "bold" to "Bold", "serif" to "Serif",
		"mono" to "Monospace", "casual" to "Casual", "cursive" to "Cursive",
	)
	val SUBTITLE_SIZES = listOf("small" to "Small", "normal" to "Normal", "large" to "Large", "huge" to "Huge")
	val SUBTITLE_COLORS = listOf(
		"white" to "White", "yellow" to "Yellow", "cyan" to "Cyan", "green" to "Green", "pink" to "Pink",
	)
	val SUBTITLE_EDGES = listOf("outline" to "Outline", "shadow" to "Drop shadow", "raised" to "Raised", "none" to "None")
	val SUBTITLE_BACKGROUNDS = listOf("none" to "None", "translucent" to "Translucent box", "solid" to "Black box")
	val SUBTITLE_POSITIONS = listOf("low" to "Low", "normal" to "Normal", "high" to "High")

	fun typefaceOf(font: String): Typeface = when (font) {
		"sans_medium" -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
		"bold" -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
		"serif" -> Typeface.SERIF
		"mono" -> Typeface.MONOSPACE
		"casual" -> Typeface.create("casual", Typeface.NORMAL)
		"cursive" -> Typeface.create("cursive", Typeface.NORMAL)
		else -> Typeface.SANS_SERIF
	}

	/** Relative to the player's default subtitle size. */
	fun sizeScale(size: String): Float = when (size) {
		"small" -> 0.95f
		"large" -> 1.45f
		"huge" -> 1.8f
		else -> 1.15f
	}

	fun colorOf(color: String): Int = when (color) {
		"yellow" -> Color.rgb(255, 235, 59)
		"cyan" -> Color.rgb(128, 222, 234)
		"green" -> Color.rgb(165, 214, 167)
		"pink" -> Color.rgb(244, 143, 177)
		else -> Color.WHITE
	}

	fun backgroundOf(background: String): Int = when (background) {
		"translucent" -> Color.argb(160, 0, 0, 0)
		"solid" -> Color.BLACK
		else -> Color.TRANSPARENT
	}

	fun bottomPadding(position: String): Float = when (position) {
		"low" -> 0.03f
		"high" -> 0.14f
		else -> 0.07f
	}

	private fun choice(context: Context, key: String, options: List<Pair<String, String>>, default: String): String =
		prefs(context).getString(key, null)?.takeIf { v -> options.any { it.first == v } } ?: default

	fun subtitleFont(context: Context) = choice(context, KEY_SUB_FONT, SUBTITLE_FONTS, "sans")
	fun subtitleSize(context: Context) = choice(context, KEY_SUB_SIZE, SUBTITLE_SIZES, "normal")
	fun subtitleColor(context: Context) = choice(context, KEY_SUB_COLOR, SUBTITLE_COLORS, "white")
	fun subtitleEdge(context: Context) = choice(context, KEY_SUB_EDGE, SUBTITLE_EDGES, "outline")
	fun subtitleBackground(context: Context) = choice(context, KEY_SUB_BACKGROUND, SUBTITLE_BACKGROUNDS, "none")
	fun subtitlePosition(context: Context) = choice(context, KEY_SUB_POSITION, SUBTITLE_POSITIONS, "normal")

	/** Styles the player's subtitle view from the saved choices (embedded styles are off, so these always win). */
	fun applySubtitleStyle(context: Context, view: SubtitleView) {
		fun number(key: String, fallback: Int) = value(context,key,"").toIntOrNull()?.coerceIn(0,100) ?: fallback
		fun ink(key: String, fallback: Int, opacity: String, percent: Int): Int {
			val rgb = value(context,key,"").toIntOrNull() ?: fallback
			return androidx.core.graphics.ColorUtils.setAlphaComponent(rgb, number(opacity,percent)*255/100)
		}
		val font = typefaceOf(subtitleFont(context))
		val edge = when (subtitleEdge(context)) {
			"shadow" -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
			"raised" -> CaptionStyleCompat.EDGE_TYPE_RAISED
			"none" -> CaptionStyleCompat.EDGE_TYPE_NONE
			else -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
		}
		view.setApplyEmbeddedStyles(false)
		view.setApplyEmbeddedFontSizes(false)
		view.setStyle(
			CaptionStyleCompat(
				ink("caption_rgb",colorOf(subtitleColor(context)),"caption_alpha",100),
				ink("box_rgb",Color.BLACK,"box_alpha",Color.alpha(backgroundOf(subtitleBackground(context)))*100/255),
				Color.TRANSPARENT,
				edge,
				ink("edge_rgb",Color.BLACK,"edge_alpha",100),
				if (enabled(context,"caption_bold",false)) Typeface.create(font,Typeface.BOLD) else font,
			),
		)
		view.setFractionalTextSize(number("caption_size",(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * sizeScale(subtitleSize(context))*400).toInt()).coerceIn(12,40)/400f)
		view.setBottomPaddingFraction(number("caption_pos",(bottomPadding(subtitlePosition(context))*100).toInt())/100f)
	}

	private fun prefs(context: Context): SharedPreferences =
		PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

	/** The saved style; anything unknown falls back to Yugen's own. */
	fun playerStyle(context: Context): String =
		prefs(context).getString(playerStyleKey, defaultStyle)?.takeIf { it in STYLE_VALUES } ?: defaultStyle

	fun isDirectLandscape(context: Context): Boolean = prefs(context).getBoolean(KEY_DIRECT_LANDSCAPE, false)

	/** Default ON: streams are picked for the user unless they turn this off. */
	fun isAutoPick(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO_PICK, true)

	fun preferredQuality(context: Context): String {
		val mobile = value(context, KEY_MOBILE, "same")
		if (mobile in QUALITY_VALUES && context.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered == true) return mobile
		return value(context, KEY_PREFERRED_QUALITY, QUALITY_BEST).takeIf { it in QUALITY_VALUES } ?: QUALITY_BEST
	}

	fun isAutoPlayNext(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTOPLAY_NEXT, true)

	fun isSwipeGestures(context: Context): Boolean = prefs(context).getBoolean(KEY_SWIPE_GESTURES, true)

	fun isSkipPrompt(context: Context): Boolean = prefs(context).getBoolean(KEY_SKIP_PROMPT, true)

	fun skipSeconds(context: Context): Int =
		prefs(context).getString(KEY_SKIP_SECONDS, "85")?.toIntOrNull()?.takeIf { it > 0 } ?: 85
}
