package org.koitharu.kotatsu.anime.settings

import android.os.Bundle
import androidx.core.view.doOnDetach
import androidx.core.view.updatePadding
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import com.google.android.material.appbar.AppBarLayout
import org.koitharu.kotatsu.main.ui.owners.AppBarOwner
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import org.koitharu.kotatsu.anime.player.*
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.anime.player.AnimePlaybackSession
import org.koitharu.kotatsu.anime.player.AnimePlayerLauncher
import org.koitharu.kotatsu.anime.player.AnimePlayerPrefs
import org.koitharu.kotatsu.reader.ui.epub.NovelTranslationLanguages
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.DropSauceTheme
import org.koitharu.kotatsu.settings.compose.ListSettingsItem
import org.koitharu.kotatsu.settings.compose.SettingsGroup
import org.koitharu.kotatsu.settings.compose.SettingsItem
import org.koitharu.kotatsu.settings.compose.SettingsScaffold
import org.koitharu.kotatsu.settings.compose.SwitchSettingsItem
import org.koitharu.kotatsu.settings.compose.rememberBooleanPref
import org.koitharu.kotatsu.settings.compose.rememberStringPref

/** Settings > Player: how episodes open, how streams are picked, and a few playback defaults. */
@AndroidEntryPoint
class AnimePlayerSettingsFragment : BaseComposeSettingsFragment(R.string.ds_player_settings) {

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		// ScrollingViewBehavior measures for the collapsed toolbar even when its title is expanded.
		val bar = (requireActivity() as AppBarOwner).appBar
		val listener = AppBarLayout.OnOffsetChangedListener { header, offset ->
			view.updatePadding(bottom = (header.totalScrollRange + offset).coerceAtLeast(0))
		}
		bar.addOnOffsetChangedListener(listener)
		view.doOnDetach { bar.removeOnOffsetChangedListener(listener) }
	}

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = ComposeView(requireContext()).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent { DropSauceTheme { CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) { AnimePlayerSettingsContent() } } }
	}
}

@Composable
private fun AnimePlayerSettingsContent() {
	val context = LocalContext.current
	var style by rememberStringPref(AnimePlayerPrefs.playerStyleKey, AnimePlayerPrefs.defaultStyle)
	val topOptions = AnimePlayerPrefs.actions(style,true)
	val bottomOptions = AnimePlayerPrefs.actions(style,false)
	val topState = key(style,"top") { rememberStringPref(AnimePlayerPrefs.barKey(style,AnimePlayerPrefs.KEY_TOP_ACTIONS),topOptions.joinToString("|"){it.key}) }
	val bottomState = key(style,"bottom") { rememberStringPref(AnimePlayerPrefs.barKey(style,AnimePlayerPrefs.KEY_BOTTOM_ACTIONS),bottomOptions.joinToString("|"){it.key}) }
	val topActions = AnimePlayerPrefs.controlOrder(topState.value,topOptions,topOptions.map{it.key})
	val bottomActions = AnimePlayerPrefs.controlOrder(bottomState.value,bottomOptions,bottomOptions.map{it.key})
	var direct by rememberBooleanPref(AnimePlayerPrefs.KEY_DIRECT_LANDSCAPE, false)
	var autoPick by rememberBooleanPref(AnimePlayerPrefs.KEY_AUTO_PICK, true)
	var quality by rememberStringPref(AnimePlayerPrefs.KEY_PREFERRED_QUALITY, AnimePlayerPrefs.QUALITY_BEST)
	var autoNext by rememberBooleanPref(AnimePlayerPrefs.KEY_AUTOPLAY_NEXT, true)
	var hold by rememberStringPref(AnimePlayerPrefs.KEY_HOLD, "2")
	var tap by rememberStringPref(AnimePlayerPrefs.KEY_TAP, "10")
	var skip by rememberStringPref(AnimePlayerPrefs.KEY_SKIP_SECONDS, "85")
	var swipeGestures by rememberBooleanPref(AnimePlayerPrefs.KEY_SWIPE_GESTURES, true)
	var skipPrompt by rememberBooleanPref(AnimePlayerPrefs.KEY_SKIP_PROMPT, true)
	// These two live in the anime player's own prefs file, so they are held as plain state here.
	var preset by remember { mutableStateOf(AnimePlaybackSession.audioPreset(context)) }
	var boost by rememberStringPref(AnimePlayerPrefs.KEY_VOLUME_BOOST, "0")
	var surround by rememberBooleanPref(AnimePlayerPrefs.KEY_SURROUND, true)
	var player by remember { mutableStateOf(AnimePlayerLauncher.selectedPlayer(context)) }
	val players = remember(player) {
		linkedMapOf(AnimePlayerLauncher.INTERNAL to "Built-in", AnimePlayerLauncher.ASK to "Ask every time").apply {
			putAll(AnimePlayerLauncher.installedPlayers(context))
			if (player !in this) put(player, "$player (unavailable)")
		}
	}

	val qualityLabels = listOf(
		stringResource(R.string.ds_player_quality_best),
		"1080p", "720p", "480p", "360p",
		stringResource(R.string.ds_player_quality_lowest),
	)

	val names = listOf("Yugen","Kototoro","Simple","Getsu")
	val styleIndex = AnimePlayerPrefs.STYLE_VALUES.indexOf(style).coerceAtLeast(0)

	var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
	Column(Modifier.fillMaxSize()) {
	SettingsScaffold(Modifier.weight(1f)) {
		item {
			LivePlayer(names, styleIndex, topActions, bottomActions) { style = AnimePlayerPrefs.STYLE_VALUES[it] }
		}

		item {
			androidx.compose.animation.AnimatedContent(targetState = page, label = "Player section") { selected ->
				androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
					when (selected) {
						0 -> {
							SettingsGroup(title = "Resume and episode handoff") {
								item { TogglePref("confirm_leave","Ask before leaving","Confirm before closing an active video",R.drawable.ic_ap_back,false) }
								item { ChoicePref("next_wait","Next episode countdown","0",listOf("Immediately","3 seconds","5 seconds","10 seconds"),listOf("0","3","5","10"),R.drawable.ic_timer) }
								item { TogglePref("resume_video","Resume from last position","Continue where you stopped",R.drawable.ic_ap_replay) }
								item { ChoicePref(AnimePlayerPrefs.KEY_STILL_ASK,"Still watching reminder","0",listOf("Off","Every 2 episodes","Every 3 episodes","Every 5 episodes"),listOf("0","2","3","5"),R.drawable.ic_timer) }
								item { TogglePref(AnimePlayerPrefs.KEY_SKIP_FILLER,"Skip filler episodes","Only when marked by the source",R.drawable.ic_ap_next,false) }
							}
							SettingsGroup(title = "Watch page & Community") {
								item { TogglePref(AnimePlayerPrefs.KEY_SHOW_COMMENTS,"Comment section","Show episode comments section on the watch page",R.drawable.ic_novel_comments,true) }
								item { TogglePref(AnimePlayerPrefs.KEY_SHOW_NOTES,"Notes section","Show timestamped notes section on the watch page",R.drawable.ic_edit,true) }
							}

						SettingsGroup(title = stringResource(R.string.ds_player_group_opening)) {
							item { pos ->
								SwitchSettingsItem(
									title = stringResource(R.string.ds_player_direct_landscape),
									subtitle = stringResource(R.string.ds_player_direct_landscape_summary),
									checked = direct,
									onCheckedChange = { direct = it },
									icon = R.drawable.ic_ap_rotate,
									shape = pos.shape,
								)
							}
							item { pos ->
								var option by rememberStringPref(AnimePlayerPrefs.KEY_RESIZE, "0")
								ListSettingsItem(title = "Picture size", icon = R.drawable.ic_ap_aspect, shape = pos.shape,
									entries = listOf("Fit", "Zoom", "Stretch"), entryValues = listOf("0", "1", "2"),
									selectedValue = option, onValueChange = { option = it })
							}
							item { pos ->
								var on by rememberBooleanPref(AnimePlayerPrefs.KEY_AUTO_PIP, true)
								SwitchSettingsItem(title = "Picture in picture", subtitle = "Keep playing in a small window when leaving the app", checked = on,
									onCheckedChange = { on = it }, icon = R.drawable.ic_ap_pip, shape = pos.shape)
							}
						}
						SettingsGroup(title = stringResource(R.string.ds_player_group_playback)) {
							item { pos ->
								SwitchSettingsItem(
									title = stringResource(R.string.ds_player_autoplay_next),
									subtitle = stringResource(R.string.ds_player_autoplay_next_summary),
									checked = autoNext,
									onCheckedChange = { autoNext = it },
									icon = R.drawable.ic_ap_next,
									shape = pos.shape,
								)
							}
							item { pos ->
								var option by rememberStringPref(AnimePlayerPrefs.KEY_START_SPEED, "1")
								ListSettingsItem(title = "Starting speed", icon = R.drawable.ic_ap_speed, shape = pos.shape,
									entries = listOf("0.5×","0.75×","Normal","1.25×","1.5×","1.75×","2×"), entryValues = listOf("0.5","0.75","1","1.25","1.5","1.75","2"),
									selectedValue = option, onValueChange = { option = it })
							}
						}
						}
						1 -> {

						org.koitharu.kotatsu.settings.compose.SettingsSectionName("Control layout",Modifier.padding(12.dp))
							Text("Top  ${topActions.size}     ·     Bottom  ${bottomActions.size}",Modifier.padding(horizontal=12.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
							ControlActionEditor("Top bar",topActions, topOptions) { topState.value = it.joinToString("|") }
							ControlActionEditor("Bottom bar",bottomActions, bottomOptions) { bottomState.value = it.joinToString("|") }
							SettingsGroup(title = "Control visibility") {
								item { ChoicePref(AnimePlayerPrefs.KEY_HIDE_DELAY,"Hide controls after","4",listOf("Never","2 seconds","3 seconds","4 seconds","5 seconds","6 seconds","10 seconds"),listOf("0","2","3","4","5","6","10"),R.drawable.ic_timer) }
								if(styleIndex==0) item { TogglePref("video_clock","Show playback times","Elapsed and remaining time on the Yugen timeline",R.drawable.ic_timer_run) }
							}
						}
						6 -> {
							SettingsGroup(title = "Gesture behavior") {
								item { TogglePref("hold_haptic","Vibration feedback","Vibrate when hold speed starts",R.drawable.ic_gesture_vertical) }
								item { TogglePref("single_pause","Single tap to pause","Tap the middle to play or pause. Tap either edge for controls.",R.drawable.ic_ap_pause,false) }
							for ((id,side) in listOf("left" to "Left","right" to "Right")) {
								item { ChoicePref("swipe_"+id,side+" side vertical swipe",if(id=="left") "light" else "sound",listOf("Brightness","Volume","Off"),listOf("light","sound","off"),R.drawable.ic_gesture_vertical) }
							}
								item { RangePref("gesture_scale","Gesture sensitivity",100,25..200,"%") }
							}
						SettingsGroup(title = "Touch controls") {
							item { pos ->
								ListSettingsItem(
									title = "Hold left to slow down · right to speed up",
									entries = listOf("Off", "0.5× / 1.5×", "0.5× / 2×", "0.5× / 3×"),
									entryValues = listOf("0", "1.5", "2", "3"),
									selectedValue = hold, onValueChange = { hold = it },
									icon = R.drawable.ic_ap_speed, shape = pos.shape,
								)
							}
							item { pos ->
								ListSettingsItem(
									title = "Double-tap seek",
									entries = listOf("5 seconds", "10 seconds", "15 seconds", "30 seconds"),
									entryValues = listOf("5","10","15","30"),
									selectedValue = tap, onValueChange = { tap = it },
									icon = R.drawable.ic_ap_forward, shape = pos.shape,
								)
							}
							item { pos ->
								SwitchSettingsItem(
									title = stringResource(R.string.ds_player_swipe_gestures),
									subtitle = stringResource(R.string.ds_player_swipe_gestures_summary),
									checked = swipeGestures,
									onCheckedChange = { swipeGestures = it },
									icon = R.drawable.ic_ap_brightness,
									shape = pos.shape,
								)
							}
							item { pos ->
								var on by rememberBooleanPref(AnimePlayerPrefs.KEY_CENTER, true)
								SwitchSettingsItem(title = "Double-tap the middle", subtitle = "Play or pause without opening controls", checked = on,
									onCheckedChange = { on = it }, icon = R.drawable.ic_ap_play, shape = pos.shape)
							}
							item { pos ->
								var on by rememberBooleanPref(AnimePlayerPrefs.KEY_HORIZONTAL, false)
								SwitchSettingsItem(title = "Swipe sideways to seek", subtitle = "Preview a time and release to jump", checked = on,
									onCheckedChange = { on = it }, icon = R.drawable.ic_ap_forward, shape = pos.shape)
							}
						}
						}
						2 -> {
							SettingsGroup(title = "Stream handling") {
								item { TogglePref("retry_server","Retry another stream","Try the next available server after a failure",R.drawable.ic_ap_replay) }
								item { TogglePref(AnimePlayerPrefs.KEY_SHOW_QUALITY,"Show stream details","Display quality in the compact player",R.drawable.ic_ap_aspect) }
							}
						SettingsGroup(title = stringResource(R.string.ds_player_group_streams)) {
							item { pos ->
								SwitchSettingsItem(
									title = stringResource(R.string.ds_player_auto_pick),
									subtitle = stringResource(R.string.ds_player_auto_pick_summary),
									checked = autoPick,
									onCheckedChange = { autoPick = it },
									icon = R.drawable.ic_ap_settings,
									shape = pos.shape,
								)
							}
							item { pos ->
								ListSettingsItem(
									title = stringResource(R.string.ds_player_quality),
									entries = qualityLabels,
									entryValues = AnimePlayerPrefs.QUALITY_VALUES,
									selectedValue = quality,
									onValueChange = { quality = it },
									icon = R.drawable.ic_ap_aspect,
									shape = pos.shape,
									enabled = autoPick,
								)
							}
							item { pos ->
								var mobile by rememberStringPref(AnimePlayerPrefs.KEY_MOBILE, "same")
								ListSettingsItem(title = "Quality on metered connections", icon = R.drawable.ic_ap_aspect, shape = pos.shape,
									entries = listOf("Same as Wi-Fi") + qualityLabels, entryValues = listOf("same") + AnimePlayerPrefs.QUALITY_VALUES,
									selectedValue = mobile, onValueChange = { mobile = it }, enabled = autoPick)
							}
							item { pos ->
								var option by rememberStringPref(AnimePlayerPrefs.KEY_BUFFER, "50")
								ListSettingsItem(title = "Read ahead", icon = R.drawable.ic_ap_forward, shape = pos.shape,
									entries = listOf("15 seconds","30 seconds","50 seconds","90 seconds","2 minutes"), entryValues = listOf("15","30","50","90","120"),
									selectedValue = option, onValueChange = { option = it })
							}
							item { pos ->
								var option by rememberStringPref(AnimePlayerPrefs.KEY_BACK_BUFFER, "0")
								ListSettingsItem(title = "Rewind buffer", icon = R.drawable.ic_ap_speed, shape = pos.shape,
									entries = listOf("Off","10 seconds","30 seconds","1 minute"), entryValues = listOf("0","10","30","60"),
									selectedValue = option, onValueChange = { option = it })
							}
						}
						}
						3 -> {
							SettingsGroup(title = "Audio languages") {
							val languages = NovelTranslationLanguages.all
							for ((key,title) in listOf("audio_first" to "Preferred audio","audio_second" to "Secondary audio")) {
								item { ChoicePref(key,title,"",listOf("Follow audio preset")+languages.map{it.second},listOf("")+languages.map{it.first},R.drawable.ic_ap_language) }
							}
							}
						SettingsGroup(title = "Sound") {
							item { pos -> ListSettingsItem(title = stringResource(R.string.ds_player_audio_preset),
								entries = listOf(stringResource(R.string.ds_player_preset_sub), stringResource(R.string.ds_player_preset_dub)),
								entryValues = listOf("sub", "dub"), selectedValue = preset,
								onValueChange = { preset = it; AnimePlaybackSession.setAudioPreset(context, it) }, icon = R.drawable.ic_ap_audio, shape = pos.shape) }
							item { pos -> ListSettingsItem(title = "Audio boost", icon = R.drawable.ic_ap_volume, shape = pos.shape,
								entries = listOf("Off", "+3 dB", "+6 dB", "+9 dB"), entryValues = listOf("0", "3", "6", "9"),
								selectedValue = boost, onValueChange = { boost = it }) }
							item { pos -> SwitchSettingsItem(title = "Match device surround capabilities",
								subtitle = "Allow multichannel audio when the connected device supports it", checked = surround,
								onCheckedChange = { surround = it }, icon = R.drawable.ic_ap_audio, shape = pos.shape) }
						}
						}
						5 -> {
							SettingsGroup(title = "Skip prompts") {
								item { TogglePref("skip_op","Opening prompt","Show during detected openings",R.drawable.ic_ap_forward) }
								item { TogglePref("skip_ed","Ending prompt","Show during detected endings",R.drawable.ic_ap_next) }
								item { TogglePref("skip_recap","Skip recaps automatically","When timestamps are available",R.drawable.ic_ap_replay,AnimePlayerPrefs.enabled(context,AnimePlayerPrefs.KEY_AUTO_SKIP,false)) }
								item { ChoicePref("skip_side","Prompt position","end",listOf("Left","Center","Right"),listOf("start","center","end"),R.drawable.ic_tune) }
							}
						SettingsGroup(title = "Opening and ending") {
							item { pos ->
								SwitchSettingsItem(
									title = stringResource(R.string.ds_player_skip_prompt),
									subtitle = stringResource(R.string.ds_player_skip_prompt_summary),
									checked = skipPrompt,
									onCheckedChange = { skipPrompt = it },
									icon = R.drawable.ic_ap_forward,
									shape = pos.shape,
								)
							}
							item { pos ->
								ListSettingsItem(
									title = stringResource(R.string.ds_player_skip_length),
									entries = AnimePlayerPrefs.SKIP_VALUES.map { "$it s" },
									entryValues = AnimePlayerPrefs.SKIP_VALUES,
									selectedValue = skip,
									onValueChange = { skip = it },
									icon = R.drawable.ic_ap_speed,
									shape = pos.shape,
								)
							}
							item { pos ->
								val old = AnimePlayerPrefs.enabled(context,AnimePlayerPrefs.KEY_AUTO_SKIP,false)
								Column {
									TogglePref("auto_op","Automatically skip opening","Jump to the end of the opening",R.drawable.ic_ap_forward,old)
									TogglePref("auto_ed","Automatically skip ending","Skip the ending when detected",R.drawable.ic_ap_next,old)
								}
							}
						}
						}
						4 -> {
						SettingsGroup(title = "Subtitle languages") {
							item { pos ->
								var option by rememberStringPref(AnimePlayerPrefs.KEY_SUB_MODE, "preset")
								ListSettingsItem(title = "Show subtitles", icon = R.drawable.ic_ap_subtitles, shape = pos.shape,
									entries = listOf("Follow audio preset","When available","Off"), entryValues = listOf("preset","on","off"),
									selectedValue = option, onValueChange = { option = it })
							}
							item { pos ->
								var option by rememberStringPref(AnimePlayerPrefs.KEY_SUB_LANG, "en")
								ListSettingsItem(title = "Preferred subtitle language", icon = R.drawable.ic_ap_language, shape = pos.shape,
								entries = listOf("Off") + NovelTranslationLanguages.all.map { it.second }, entryValues = listOf("") + NovelTranslationLanguages.all.map { it.first },
									selectedValue = option, onValueChange = { option = it })
							}
							item { pos ->
								var option by rememberStringPref(AnimePlayerPrefs.KEY_SUB_LANG2, "")
								ListSettingsItem(title = "Second subtitle language", icon = R.drawable.ic_ap_language, shape = pos.shape,
									entries = listOf("Off") + NovelTranslationLanguages.all.map { it.second }, entryValues = listOf("") + NovelTranslationLanguages.all.map { it.first },
									selectedValue = option, onValueChange = { option = it })
							}
						}
						CaptionAppearance()
						}
						7 -> {
							SettingsGroup(title = "Screen") {
								item { TogglePref("keep_screen","Keep screen awake","Prevent sleep during playback",R.drawable.ic_ap_brightness) }
							}
						SettingsGroup(title = "Playback app") {
							item { pos ->
								ListSettingsItem(
									title = "Video player",
									entries = players.values.toList(),
									entryValues = players.keys.toList(),
									selectedValue = player,
									onValueChange = {
										player = it
										AnimePlayerLauncher.setPlayer(context, it)
									},
									icon = R.drawable.ic_ap_pip,
									shape = pos.shape,
								)
							}
						}
						}
					}
				}
			}
		}
		}
	PlayerTabs(
				listOf(R.drawable.ic_ap_play to "Playing", R.drawable.ic_ap_rotate to "Controls",
					R.drawable.ic_ap_aspect to "Streams", R.drawable.ic_ap_audio to "Sound",
					R.drawable.ic_ap_subtitles to "Subtitles", R.drawable.ic_ap_forward to "Skip",
					R.drawable.ic_gesture_vertical to "Touch", R.drawable.ic_ap_pip to "Player"),
				page, { page = it },
			)
    }
}

@Composable
private fun ControlActionEditor(
	title: String,
	order: List<String>,
	options: List<AnimePlayerPrefs.ControlAction>,
	onOrderChanged: (List<String>) -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val labels = options.associateBy { it.key }
	Column(
		Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(org.koitharu.kotatsu.settings.compose.settingsCardColor()).padding(10.dp),
		verticalArrangement = Arrangement.spacedBy(6.dp),
	) {
		Row(Modifier.fillMaxWidth().padding(start=6.dp),verticalAlignment=Alignment.CenterVertically) {
			Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,color=colors.onSurface)
			TextButton(onClick={onOrderChanged(options.map{it.key})}) { Text("Reset") }
		}
		order.forEachIndexed { index, key ->
			val action = labels[key] ?: return@forEachIndexed
			Surface(
				modifier = Modifier.fillMaxWidth(),
				shape = RoundedCornerShape(if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularSettings) 2.dp else 14.dp),
				color = colors.surfaceContainerHigh,
			) {
				Row(
					Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Icon(painterResource(action.icon), null, tint = colors.primary, modifier = Modifier.size(22.dp))
					Text(action.title, Modifier.weight(1f).padding(start = 10.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
						style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
					IconButton(enabled = index > 0, onClick = {
						val changed = order.toMutableList()
						changed.add(index - 1, changed.removeAt(index))
						onOrderChanged(changed)
					}) {
						Icon(painterResource(R.drawable.ic_ap_expand), "Move ${action.title} up",
							modifier = Modifier.rotate(180f))
					}
					IconButton(enabled = index < order.lastIndex, onClick = {
						val changed = order.toMutableList()
						changed.add(index + 1, changed.removeAt(index))
						onOrderChanged(changed)
					}) {
						Icon(painterResource(R.drawable.ic_ap_expand), "Move ${action.title} down")
					}
					IconButton(onClick = { onOrderChanged(order - key) }) {
						Icon(painterResource(R.drawable.ic_ap_close), "Remove ${action.title}", tint = colors.onSurfaceVariant)
					}
				}
			}
		}
		if (order.isEmpty()) {
			Text("No actions shown. Add one below.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
		}

		val available = options.filter { it.key !in order }
		if (available.isNotEmpty()) {
			Text("Add an action", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
				modifier = Modifier.padding(top = 4.dp))
			Row(
				Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
				horizontalArrangement = Arrangement.spacedBy(6.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				available.forEach { action ->
					Surface(
						modifier = Modifier.clip(RoundedCornerShape(if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularSettings) 2.dp else 14.dp))
							.clickable { onOrderChanged(order + action.key) },
						shape = RoundedCornerShape(if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularSettings) 2.dp else 14.dp),
						color = colors.surfaceContainerHigh,
					) {
						Row(Modifier.padding(horizontal = 11.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
							Icon(painterResource(action.icon), null, tint = colors.primary, modifier = Modifier.size(18.dp))
							Text(action.title, Modifier.padding(start = 7.dp), style = MaterialTheme.typography.labelMedium,
								color = colors.onSurface)
						}
					}
				}
			}
		}
	}
}


@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PlayerTabs(options: List<Pair<Int, String>>, selected: Int, choose: (Int) -> Unit) {
	val state = rememberLazyListState()
	val c = MaterialTheme.colorScheme
	BoxWithConstraints(
		Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)
			.clip(MaterialTheme.shapes.extraLarge).background(c.surfaceContainerHigh).padding(7.dp),
	) {
		val slots = ((maxWidth + 7.dp) / 90.dp).toInt().coerceIn(1, options.size)
		val width = (maxWidth - 7.dp * (slots - 1)) / slots
		LaunchedEffect(selected, slots) {
			state.animateScrollToItem((selected - slots / 2).coerceIn(0, options.size - slots))
		}
		LazyRow(
			Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large), state = state,
			flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start),
			horizontalArrangement = Arrangement.spacedBy(7.dp),
		) {
			items(options.size) { i ->
				val active = i == selected
				val fill by androidx.compose.animation.animateColorAsState(if (active) c.primary else c.surfaceContainerLowest)
				val ink by androidx.compose.animation.animateColorAsState(if (active) c.onPrimary else c.onSurface)
				Column(
					Modifier.width(width).heightIn(min = 66.dp).clip(MaterialTheme.shapes.large)
						.background(fill).clickable { choose(i) }.padding(vertical = 8.dp),
					horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
				) {
					Icon(painterResource(options[i].first), null, Modifier.size(23.dp), tint = ink)
					Text(options[i].second, Modifier.padding(top = 4.dp), color = ink, style = MaterialTheme.typography.labelMedium)
				}
			}
		}
	}
}

@Composable
private fun LivePlayer(names:List<String>, index:Int, top:List<String>, bottom:List<String>, choose:(Int)->Unit) {
    val c = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var pos by remember { mutableLongStateOf(196000L) }
    LaunchedEffect(playing) { while(playing) { kotlinx.coroutines.delay(1000); pos=(pos+1000)%1440000 } }
    val toggle = { playing = !playing }
    val noop:()->Unit = {}
    val actions = PlayerChromeActions(noop,toggle,{pos=it},{pos=(pos+it).coerceIn(0L,1440000L)},noop,noop,noop,noop,noop,noop,noop,noop,noop,noop,noop,noop,noop)
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(org.koitharu.kotatsu.settings.compose.settingsCardColor()).padding(12.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Live player preview",Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,color=c.onSurfaceVariant)
            Text("Updates as you customize",style=MaterialTheme.typography.labelSmall,color=c.primary)
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Player style",Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,color=c.onSurface)
            Box {
                Row(Modifier.clickable { menu=true }.height(48.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(names[index],style=MaterialTheme.typography.titleSmall,color=c.onSurface)
                    Icon(painterResource(R.drawable.ic_ap_expand),"Choose style",Modifier.padding(start=8.dp).size(20.dp),tint=c.primary)
                }
                DropdownMenu(expanded=menu,onDismissRequest={menu=false},shape=MaterialTheme.shapes.large) {
                    names.forEachIndexed { i,name -> DropdownMenuItem(text={Text(name)},onClick={choose(i);menu=false},trailingIcon={if(i==index) Icon(painterResource(R.drawable.ic_ap_check),null,tint=c.primary)}) }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(16f/9).clip(MaterialTheme.shapes.large)
            .background(Brush.linearGradient(listOf(c.surfaceContainerLowest,c.primaryContainer,c.tertiaryContainer,c.surfaceContainerLowest)))) {
            val ratio = maxWidth/740.dp
            CompositionLocalProvider(LocalContentColor provides c.onSurface) {
            Box(Modifier.requiredSize(740.dp,416.dp).scale(ratio)) {
                // Keep the outgoing skin paired with its own controls until the fade completes.
                androidx.compose.animation.Crossfade(Triple(index, top, bottom), label = "Player style") { (which, top, bottom) ->
                    val model = PlayerChrome("Tougen Anki","Episode 3","Episode 3","1080p",playing,pos,1440000L,1f,"Fit",true,true,true,true,85,top,bottom)
                    when(which) {
                        1 -> KototoroControls(model,actions)
                        2 -> ModernControls(model,actions)
                        3 -> GetsuControls(model,actions)
                        else -> Column(Modifier.fillMaxSize().padding(18.dp)) {
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                top.forEachIndexed { slot,key ->
                                    if ("title" !in top && slot == (if(top.firstOrNull()=="back") 1 else 0)) Spacer(Modifier.weight(1f))
                                    if(key=="title") Column(Modifier.weight(1f)) { Text(model.animeTitle,fontSize=24.sp);Text(model.episodeChip,fontSize=20.sp) }
                                    else Icon(painterResource(AnimePlayerPrefs.TOP_ACTIONS.firstOrNull{it.key==key}?.icon ?: return@forEachIndexed),null,Modifier.padding(12.dp).size(32.dp))
                                }
                            }
                            Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(84.dp,Alignment.CenterHorizontally),verticalAlignment=Alignment.CenterVertically) {
                                Icon(painterResource(R.drawable.ic_ap_prev),null,Modifier.size(48.dp))
                                Icon(painterResource(if(playing) R.drawable.ic_ap_pause else R.drawable.ic_ap_play),"Preview playback",Modifier.size(84.dp).clickable(onClick=toggle))
                                Icon(painterResource(R.drawable.ic_ap_next),null,Modifier.size(48.dp))
                            }
                            ThinTrack(pos/1440000f,true,c.primary,5.dp,18.dp,Modifier.fillMaxWidth()){pos=(it*1440000).toLong()}
                            Row(Modifier.fillMaxWidth()) {
                                val split = AnimePlayerPrefs.rightGroupStart(bottom)
                                bottom.forEachIndexed { slot,key ->
                                    if (slot == split) Spacer(Modifier.weight(1f))
                                    Icon(painterResource(AnimePlayerPrefs.BOTTOM_ACTIONS.firstOrNull{it.key==key}?.icon ?: return@forEachIndexed),null,Modifier.padding(12.dp).size(32.dp)) } }
                        }
                    }
                }
            }
            }
            CaptionSample(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.72f).padding(bottom=52.dp),compact=true)
        }
    }
}

@Composable
private fun CaptionSample(modifier:Modifier,compact:Boolean=false) {
    val ctx=LocalContext.current
    val prefs=androidx.preference.PreferenceManager.getDefaultSharedPreferences(ctx)
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(prefs) {
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { _,_-> revision++ }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val current=revision
    AndroidView(factory={ androidx.media3.ui.SubtitleView(it).apply {
        setCues(listOf(androidx.media3.common.text.Cue.Builder().setText("The night is still young.").build()))
    } },modifier=modifier,update={ if(current>=0) {
            AnimePlayerPrefs.applySubtitleStyle(ctx,it)
            if(compact) {
                val base=21.32f*AnimePlayerPrefs.sizeScale(AnimePlayerPrefs.subtitleSize(ctx))
                val size=prefs.getString("caption_size",null)?.toFloatOrNull() ?: base
                it.setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,(size*.54f).coerceAtLeast(10f))
            }
        } })
}

@Composable
private fun TogglePref(key:String,title:String,hint:String,icon:Int,initial:Boolean=true) {
    var v by rememberBooleanPref(key,initial)
    SwitchSettingsItem(title=title,subtitle=hint,icon=icon,checked=v,onCheckedChange={v=it},shape=MaterialTheme.shapes.large)
}

@Composable
private fun ChoicePref(key:String,title:String,initial:String,labels:List<String>,values:List<String>,icon:Int) {
    var v by rememberStringPref(key,initial)
    ListSettingsItem(title=title,icon=icon,shape=MaterialTheme.shapes.large,entries=labels,entryValues=values,selectedValue=v,onValueChange={v=it})
}

@Composable
private fun RangePref(key:String,title:String,initial:Int,range:IntRange,unit:String="%") {
    var v by rememberStringPref(key,initial.toString())
    val n=v.toIntOrNull() ?: initial
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp)) {
        Row { Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleSmall); Text("$n$unit",color=MaterialTheme.colorScheme.primary) }
        Slider(value=n.toFloat(),onValueChange={v=it.toInt().toString()},valueRange=range.first.toFloat()..range.last.toFloat())
    }
}

@Composable
private fun CaptionInk(key:String,title:String,initial:Int) {
    var value by rememberStringPref(key,initial.toString())
    val c=MaterialTheme.colorScheme
    var custom by remember { mutableStateOf(false) }
    var hex by remember { mutableStateOf("") }
    Column(Modifier.padding(12.dp)) {
        Text(title,style=MaterialTheme.typography.titleSmall)
        Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            (AnimePlayerPrefs.SUBTITLE_COLORS.map { AnimePlayerPrefs.colorOf(it.first) }+android.graphics.Color.BLACK+listOfNotNull(value.toIntOrNull())).distinct().forEach { rgb ->
                androidx.compose.material3.Surface(onClick={value=rgb.toString()},shape=RoundedCornerShape(50),color=Color(rgb),border=androidx.compose.foundation.BorderStroke(if(value==rgb.toString()) 4.dp else 1.dp,c.outline),modifier=Modifier.size(32.dp)) {}
            }
            TextButton(onClick={hex="%06X".format((value.toIntOrNull()?:initial) and 0xffffff);custom=true}) { Text("Custom") }
        }
    }
    if(custom) AlertDialog(onDismissRequest={custom=false},title={Text(title)},text={OutlinedTextField(value=hex,onValueChange={hex=it.removePrefix("#").take(6)},label={Text("Hex RGB")})},confirmButton={TextButton(enabled=hex.matches(Regex("[A-Fa-f0-9]{6}")),onClick={value=android.graphics.Color.parseColor("#"+hex).toString();custom=false}){Text("Apply")}})
}

@Composable
private fun CaptionAppearance() {
    val ctx=LocalContext.current
    val prefs=AnimePlayerPrefs
    SettingsGroup(title="Appearance") {
        item { CaptionSample(Modifier.fillMaxWidth().height(172.dp).clip(MaterialTheme.shapes.large).background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primaryContainer,MaterialTheme.colorScheme.scrim)))) }
        item { RangePref("caption_size","Text size",(21.32f*prefs.sizeScale(prefs.subtitleSize(ctx))).toInt(),12..40,"") }
        item { RangePref("caption_pos","Vertical position",(100*prefs.bottomPadding(prefs.subtitlePosition(ctx))).toInt(),0..90) }
        item { CaptionInk("caption_rgb","Text color",prefs.colorOf(prefs.subtitleColor(ctx))) }
        item { RangePref("caption_alpha","Text opacity",100,20..100) }
        item { ChoicePref(prefs.KEY_SUB_EDGE,"Outline style","outline",prefs.SUBTITLE_EDGES.map{it.second},prefs.SUBTITLE_EDGES.map{it.first},R.drawable.ic_tune) }
        item { CaptionInk("edge_rgb","Outline color",android.graphics.Color.BLACK) }
        item { RangePref("edge_alpha","Outline opacity",100,0..100) }
        item { CaptionInk("box_rgb","Background box",android.graphics.Color.BLACK) }
        item { RangePref("box_alpha","Background opacity",android.graphics.Color.alpha(prefs.backgroundOf(prefs.subtitleBackground(ctx)))*100/255,0..100) }
        item { ChoicePref(prefs.KEY_SUB_FONT,"Font","sans",prefs.SUBTITLE_FONTS.map{it.second},prefs.SUBTITLE_FONTS.map{it.first},R.drawable.ic_size_large) }
        item { TogglePref("caption_bold","Bold text","Use a heavier font weight",R.drawable.ic_scope_novel,false) }
    }
    TextButton(onClick={
        val editor=androidx.preference.PreferenceManager.getDefaultSharedPreferences(ctx).edit()
        listOf("caption_size","caption_pos","caption_rgb","caption_alpha","edge_rgb","edge_alpha","box_rgb","box_alpha","caption_bold",prefs.KEY_SUB_EDGE,prefs.KEY_SUB_FONT,prefs.KEY_SUB_SIZE,prefs.KEY_SUB_POSITION,prefs.KEY_SUB_COLOR,prefs.KEY_SUB_BACKGROUND).forEach { editor.remove(it) }
        editor.apply()
    }) { Text("Reset appearance") }
}
