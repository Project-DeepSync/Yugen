package org.koitharu.kotatsu.settings.plugins

import org.koitharu.kotatsu.R
import androidx.compose.ui.res.stringResource
import org.koitharu.kotatsu.settings.compose.rememberBooleanPref
import org.koitharu.kotatsu.settings.compose.SettingsSwitch
import org.koitharu.kotatsu.settings.compose.SettingsItem
import org.koitharu.kotatsu.settings.compose.SettingsGroup
import org.koitharu.kotatsu.settings.compose.CategoryPalette
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import org.koitharu.kotatsu.core.prefs.*
import org.koitharu.kotatsu.main.ui.nav.*
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Shape

@Composable
internal fun StyleChooser(
	settings: AppSettings, showPacks: Boolean, showDock: Boolean, apply: () -> Unit, onboarding: Boolean = false,
	showImport: Boolean = true, importOnly: Boolean = false,
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val cs = MaterialTheme.colorScheme
	val active = settings.activeStyle
	val shape = RoundedCornerShape(UiPackRuntime.radius.dp)
	val grounded = UiPackRuntime.grounded
	var error by remember { mutableStateOf(false) }
	var candidate by remember { mutableStateOf<String?>(null) }
	val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
		if (uri != null) scope.launch {
			try {
				candidate = withContext(Dispatchers.IO) {
					require(uri.scheme == "content")
					requireNotNull(context.contentResolver.openInputStream(uri)).bufferedReader().use { reader ->
						val text = StringBuilder()
						val buffer = CharArray(2048)
						while (true) {
							val n = reader.read(buffer)
							if (n < 0) break
							require(text.length + n <= 16384)
							text.append(buffer, 0, n)
						}
						text.toString().also { StylePlugin.parse(it) }
					}
				}
				error = false
			} catch (e: CancellationException) { throw e } catch (_: Exception) { error = true }
		}
	}
	candidate?.let { raw ->
		val plugin = remember(raw) { StylePlugin.parse(raw) }
		val replace = settings.stylePlugins.any { it.id == plugin.id }
		AlertDialog(onDismissRequest = { candidate = null }, shape = shape,
			title = { Text(plugin.name) },
			text = { Text(listOfNotNull(plugin.id, plugin.geometry.name, plugin.scheme?.name, plugin.dock.name, plugin.font?.label, plugin.icons?.label).joinToString(" · ")) },
			confirmButton = { TextButton(onClick = {
				candidate = null
				try { settings.selectStyle(settings.installStyle(raw)); apply() }
				catch (_: IllegalArgumentException) { error = true }
			}) { Text(if (replace) "Replace and apply" else "Install and apply") } },
			dismissButton = { TextButton(onClick = { candidate = null }) { Text("Cancel") } })
	}
	Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
		if (showPacks && !importOnly) {
			settings.availableInterfaces.forEach { pack ->
				val selected = active == pack
				val square = pack.radius <= 4
				val tile = RoundedCornerShape(pack.radius.dp)
				val tone = if (selected) cs.primary else cs.onSurfaceVariant
				Surface(onClick = {
					if (!selected) {
						settings.selectStyle(pack)
						apply()
					}
				}, shape = tile, contentColor = cs.onSurface, color = if (selected) androidx.compose.ui.graphics.lerp(cs.surface, cs.primary, .16f) else cs.surfaceContainer,
					border = BorderStroke(1.dp, tone.copy(alpha = if (selected) .8f else .18f))) {
					Row(Modifier.fillMaxWidth().padding(if (onboarding) 20.dp else 16.dp), verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(16.dp)) {
						Column(Modifier.width(if (onboarding) 100.dp else 90.dp).background(cs.surface, tile).padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
							Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
								repeat(if (square) 2 else 3) { i ->
									Spacer(Modifier.weight(if (i == 0) 2f else 1f).height(if (onboarding) 70.dp else 56.dp)
										.background(Brush.linearGradient(listOf(tone.copy(.85f - i*.2f), cs.surfaceVariant)), RoundedCornerShape(if (square) 1.dp else 7.dp)))
								}
							}
							Spacer(Modifier.fillMaxWidth(if (pack.grounded) 1f else .82f).height(10.dp).background(tone, tile).align(Alignment.CenterHorizontally))
						}
						Column(Modifier.weight(1f)) {
							Text(pack.name, fontFamily = if (square) FontFamily.Monospace else FontFamily.Default,
								style = MaterialTheme.typography.titleLarge, fontSize = if (onboarding) 24.sp else 20.sp, fontWeight = FontWeight.Bold)
							Text(pack.description.ifBlank { listOfNotNull(pack.scheme?.name, pack.dock.name, pack.font?.label).joinToString(" · ") }, style = MaterialTheme.typography.bodyMedium, fontSize = if (onboarding) 16.sp else 14.sp, lineHeight = 21.sp)
						}
						if (selected) Text("✓", fontWeight = FontWeight.Bold)
					}
				}
				pack.navigationOption?.let { option ->
					var enabled by remember(pack.id) { mutableStateOf(settings.navigationEnabled(pack)) }
					val setEnabled: (Boolean) -> Unit = { value ->
						enabled = value
						settings.setNavigationEnabled(pack, value)
						if (selected) apply()
					}
					SettingsItem(title = option.label, subtitle = option.description, shape = tile,
						onClick = { setEnabled(!enabled) },
						trailing = { SettingsSwitch(checked = enabled, enabled = true, onCheckedChange = setEnabled) })
				}
			}
		}
		if (showImport && (showPacks || importOnly)) {
			if (importOnly) settings.availableInterfaces.forEach { plugin ->
				Row(Modifier.fillMaxWidth().background(cs.surfaceContainer, shape).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
					TextButton(modifier = Modifier.weight(1f), enabled = active != plugin, onClick = { settings.selectStyle(plugin); apply() }) {
						Text(if (active == plugin) "✓ " + plugin.name else plugin.name, color = cs.onSurface)
					}
					if (settings.isBundled(plugin)) {
						Text("Built in", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
					} else TextButton(onClick = { settings.removeStyle(plugin); apply() }) { Text("Remove") }
				}
			}
			OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, shape = shape, modifier = Modifier.fillMaxWidth().height(54.dp)) { Text("Import a UI plugin", fontSize = 16.sp) }
			if (error) Text("Couldn’t load this plugin. Use a version 1 JSON file up to 16,384 characters. You can install up to 32.", color = cs.error)
		}
		if (showDock && !importOnly) {
			if (!onboarding) {
				var left by rememberBooleanPref(AppSettings.KEY_PROFILE_LEFT, false)
				Text("Top controls", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
				val choices = listOf("Menu on right", "Profile on left")
				StyleOptions(choices[if (left) 1 else 0], choices) { label ->
					left = label == choices[1]
					apply()
				}
				Text(if (left) "The profile turns into Tune when preferences open. Settings stays on the right."
					else "Settings on the left and quick preferences on the right in Favourites, Explore and History.",
					style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
			}
			var finish by remember(settings.uiPack, active) { mutableStateOf(settings.dockFinish) }
			var resumeStyle by org.koitharu.kotatsu.settings.compose.rememberStringPref(AppSettings.KEY_CONTINUE_STRIP_STYLE, ContinueStyle.COMPACT.name)
			var showStrip by rememberBooleanPref(AppSettings.KEY_SHOW_CONTINUE_STRIP, true)
			var autoHide by rememberBooleanPref(AppSettings.KEY_AUTO_HIDE_CONTINUE, false)
			var dockBlur by rememberBooleanPref(AppSettings.KEY_DOCK_BLUR, true)
			var dockStyle by remember(active) { mutableStateOf(settings.dockStyle) }
			val yugen = active?.id == "builtin.yugen"
			Text(if (grounded) "Dock" else if (yugen) "Dock style" else "Dock finish", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
			if (yugen) {
				StyleOptions(dockStyle.label, DockStyle.entries.map { it.label }) { label ->
					dockStyle = DockStyle.entries.first { it.label == label }
					settings.dockStyle = dockStyle
					UiPackRuntime.refresh(settings)
					if (!onboarding) apply()
				}
				Text(when {
					settings.isLegacyNavigationBar -> "Turn off legacy navigation in Appearance to use this dock."
					dockStyle == DockStyle.EDGE_SHARP -> "A straight, full-width bar without the fade. Turn off Dock blur for a solid finish."
					!showStrip && dockStyle != DockStyle.CLASSIC -> "Continue strip is off."
					dockStyle == DockStyle.CLASSIC -> "Tap to continue. Swipe up on the floating button to switch modes."
					dockStyle.floating && ContinueStyle.from(resumeStyle).integrated && ContinueStyle.from(resumeStyle) != ContinueStyle.DUAL ->
						"Tap the center button for Community or to post. Swipe up to switch modes."
					dockStyle.floating -> "Tap the floating button for Community. Swipe up to switch modes. Continue appears above the dock."
					else -> "Continue appears above the dock. Hold a tab to switch modes."
				}, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
			}
			val items = remember(dockStyle) { settings.mainNavItems
				.map { FloatingNavBarItem(it.id, it.title, it.icon) } }
			var selected by remember(dockStyle) { mutableIntStateOf(items.first().id) }
			BoxWithConstraints(Modifier.fillMaxWidth().background(
				Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer, cs.surfaceVariant)), shape),
				contentAlignment = Alignment.Center) {
				val width = maxWidth.coerceAtLeast(376.dp)
				val factor = maxWidth.value / width.value
				Box(Modifier.requiredWidth(width).scale(factor).padding(if (grounded) 0.dp else 8.dp),
					contentAlignment = Alignment.Center) {
					if (grounded) {
						GetsuDock(items, selected, "Continue reading".takeIf { showStrip }, 0, { selected = it }, {}, {})
					} else if (yugen && dockStyle != DockStyle.CLASSIC) {
						YugenDock(dockStyle, items, selected, selected == R.id.nav_community,
							org.koitharu.kotatsu.core.ui.widgets.dockColors(context, finish), false,
							org.koitharu.kotatsu.main.ui.nav.DockResume("Continue reading", "Chapter 12", .42f).takeIf { showStrip }, stripStyle = ContinueStyle.from(resumeStyle), onSelect = { selected = it })
					} else {
						FloatingNavBar(items = items, selectedId = selected, showLabels = true,
							colors = org.koitharu.kotatsu.core.ui.widgets.dockColors(context, finish),
							onItemSelected = { selected = it }, onItemReselected = {}, showContinue = true)
					}
				}
			}
			if (onboarding && yugen && dockStyle == DockStyle.CLASSIC) {
				Text("Classic uses a floating Continue button. Choose another dock to customise the Continue strip.", color = cs.onSurfaceVariant)
				TextButton(onClick = {
					dockStyle = DockStyle.PILL
					settings.dockStyle = dockStyle
					showStrip = true
					UiPackRuntime.refresh(settings)
				}) { Text("Use expanding pill with Continue strip") }
			}
			if (grounded || (yugen && dockStyle != DockStyle.CLASSIC)) {
				FrostOption(stringResource(R.string.show_continue_strip), stringResource(R.string.show_continue_strip_summary), showStrip, shape) { showStrip = it }
			}
			if (showStrip && yugen && dockStyle != DockStyle.CLASSIC) {
				Text(stringResource(R.string.continue_style), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
				StyleOptions(ContinueStyle.from(resumeStyle).label, ContinueStyle.entries.map { it.label },
					ContinueStyle.entries.map { it.group }) { label ->
					resumeStyle = ContinueStyle.entries.first { it.label == label }.name
				}
				FrostOption(stringResource(R.string.auto_hide_continue), stringResource(R.string.auto_hide_continue_summary), autoHide, shape) { autoHide = it }
			}
			if (yugen) Text("Dock finish", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
			Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
				if (!grounded) DockFinish.entries.forEach { option ->
					FilterChip(selected = finish == option, onClick = {
						finish = option
						settings.dockFinish = option
						UiPackRuntime.refresh(settings)
						if (!onboarding) apply()
					}, shape = shape, label = { Text(when (option) {
						DockFinish.GLASS -> "Frosted glass"
						DockFinish.SOLID -> "Solid"
					}) })
				}
			}
			if (!grounded) {
				if (yugen && finish == DockFinish.GLASS) {
					FrostOption(stringResource(R.string.dock_blur), stringResource(R.string.dock_blur_summary), dockBlur, shape) {
						dockBlur = it
						UiPackRuntime.refresh(settings)
						if (!onboarding) apply()
					}
				}
				var topFrost by remember { mutableStateOf(settings.isTopFrostEnabled) }
				var readerFrost by remember { mutableStateOf(settings.isReaderFrostEnabled) }
				if (onboarding) {
					FrostOption("Top controls follow frosted glass",
						"The logo, search, downloads and settings buttons get the same blurred glass as the dock.",
						topFrost, shape) {
						topFrost = it
						settings.isTopFrostEnabled = it
						UiPackRuntime.refresh(settings)
						if (!onboarding) apply()
					}
				}
				// Settings > Plugins already has this switch in its own Reader group
				if (onboarding) {
					FrostOption("Frosted glass in the reader",
						"The reader's progress bar and quick settings are blurred too. Off makes them plain black.",
						readerFrost, shape) {
						readerFrost = it
						settings.isReaderFrostEnabled = it
						UiPackRuntime.refresh(settings)
					}
				}
			}
		}
	}
}

@Composable
private fun FrostOption(title: String, summary: String, checked: Boolean, shape: Shape, onChange: (Boolean) -> Unit) {
	val cs = MaterialTheme.colorScheme
	Surface(onClick = { onChange(!checked) }, shape = shape, color = cs.surfaceContainer, contentColor = cs.onSurface,
		modifier = Modifier.fillMaxWidth()) {
		Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(12.dp)) {
			Column(Modifier.weight(1f)) {
				Text(title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
				Text(summary, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
			}
			Switch(checked = checked, onCheckedChange = onChange)
		}
	}
}

@Composable
internal fun ComponentPicker(settings: AppSettings, apply: () -> Unit) {
	val ctx = LocalContext.current
	val scope = rememberCoroutineScope()
	var kind by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
	var message by remember { mutableStateOf("") }
	fun change(block: () -> Unit) {
		scope.launch {
			try {
				withContext(Dispatchers.IO) { block() }
				apply()
			} catch (e: CancellationException) { throw e }
			catch (_: Exception) { message = "Couldn’t apply this component. Check the file format and size." }
		}
	}
	val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
		val slot = kind
		if (uri != null) change { Components.install(ctx, slot, uri) }
	}
	Column(Modifier.padding(vertical = 16.dp)) {
		val cs = MaterialTheme.colorScheme
		SettingsGroup(title = "Independent plugins") {
			listOf(Triple("font", "Font", R.drawable.ic_ap_language),
				Triple("icons", "Dock icons", R.drawable.ic_grid),
				Triple("motion", "List animation", R.drawable.ic_play_circle)).forEach { (key, label, symbol) ->
				item { pos ->
					val installed = when (key) {
						"font" -> Components.font != null
						"icons" -> Components.icons.isNotEmpty()
						else -> Components.motion != null
					}
					val format = if (key == "font") "TTF or OTF" else "JSON"
					SettingsItem(title = label, subtitle = (if (installed) "Replace · " else "Import · ") + format,
						icon = symbol, iconColors = CategoryPalette.forKey("appearance"), shape = pos.shape,
						onClick = { kind = key; picker.launch(arrayOf("*/*")) }, trailing = {
							if (installed) TextButton(onClick = { change { Components.remove(ctx, key) } }) {
								Text("Remove", color = cs.error)
							} else Icon(rememberAnyDrawablePainter(R.drawable.ic_upload_file), null, tint = cs.primary)
						})
				}
			}
		}
		if (message.isNotEmpty()) Text(message, color = cs.error)
	}
}

@Composable
private fun StyleOptions(current: String, labels: List<String>, groups: List<String> = emptyList(), choose: (String) -> Unit) {
	var expanded by remember { mutableStateOf(false) }
	val colors = MaterialTheme.colorScheme
	Surface(onClick = { expanded = !expanded }, shape = RoundedCornerShape(20.dp), color = colors.surfaceContainer) {
		Column(Modifier.fillMaxWidth().padding(8.dp)) {
			Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
				Text(current, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
				Text(if (expanded) "Close" else "Change", color = colors.primary, style = MaterialTheme.typography.labelLarge)
			}
			androidx.compose.animation.AnimatedVisibility(expanded) {
				Column {
					labels.forEachIndexed { index, label ->
						if (groups.isNotEmpty() && groups.getOrNull(index - 1) != groups[index]) {
							Text(groups[index], Modifier.padding(12.dp), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
						}
						Surface(onClick = { expanded = false; if (current != label) choose(label) },
							color = if (current == label) colors.primaryContainer else Color.Transparent,
							shape = RoundedCornerShape(14.dp)) {
							Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
								Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
								if (current == label) Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_check), "Selected", Modifier.size(20.dp))
							}
						}
					}
				}
			}
		}
	}
}
