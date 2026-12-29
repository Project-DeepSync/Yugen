package org.koitharu.kotatsu.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon as LauncherIcon
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.*
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.main.ui.MainActivity
import org.koitharu.kotatsu.settings.compose.ActionSettingsItem
import java.io.File

private enum class Mark(val icon: Int) {
	Original(R.mipmap.ic_launcher), Iris(R.mipmap.yugen_iris), Ocean(R.mipmap.yugen_ocean),
	Jade(R.mipmap.yugen_jade), Rose(R.mipmap.yugen_rose), Ember(R.mipmap.yugen_ember),
	Getsu(R.mipmap.yugen_getsu), ShinYomi(R.mipmap.yugen_shinyomi)
}

private enum class Label { Default, Getsu, DeepSync, ShinYomi }

private data class LauncherChoice(val label: Label, val mark: Mark) {
	fun component(ctx: Context) = ComponentName(ctx, "${ctx.packageName}.launcher.$label$mark")
	fun title() = if (label == Label.Default) "Yugen" else label.name
}

private val choices = Label.entries.flatMap { label -> Mark.entries.map { LauncherChoice(label, it) } }

private fun Context.currentLauncher() = choices.firstOrNull {
	packageManager.getComponentEnabledSetting(it.component(this)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
} ?: choices.first()

private fun Context.changeLauncher(next: LauncherChoice) {
	val changes = (listOf(next) + choices.filter { it != next }).map { choice ->
		choice.component(this) to if (choice == next) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
		else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
	}.filter { (component, state) ->
		val current = packageManager.getComponentEnabledSetting(component)
		current != state && (current != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT ||
			component == choices.first().component(this) || state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
	}
	if (changes.isEmpty()) return
	if (Build.VERSION.SDK_INT >= 33) {
		packageManager.setComponentEnabledSettings(changes.map { (id, state) ->
			PackageManager.ComponentEnabledSetting(id, state, PackageManager.DONT_KILL_APP)
		})
	} else {
		// Enable first so an interrupted switch always leaves an accessible launcher.
		for ((id, state) in changes) packageManager.setComponentEnabledSetting(id, state, PackageManager.DONT_KILL_APP)
	}
}

private fun themeName(getsu: Boolean) = if (getsu) Label.Getsu else Label.Default

private fun themeMark(getsu: Boolean) = if (getsu) Mark.Getsu else Mark.Original

internal fun syncLauncherName(ctx: Context, getsu: Boolean) {
	val prefs = ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE)
	if (prefs.contains("getsu") && prefs.getBoolean("getsu", false) == getsu) return
	val active = ctx.currentLauncher()
	val next = LauncherChoice(
		if (prefs.getBoolean("follow", true)) themeName(getsu) else active.label,
		if (prefs.getBoolean("followIcon", true)) themeMark(getsu) else active.mark,
	)
	if (active != next) ctx.changeLauncher(next)
	prefs.edit().putBoolean("getsu", getsu).apply()
}

internal data class SplashIdentity(val name: String, val logo: Int, val custom: Bitmap? = null, val tint: Int? = null) {
	fun drawable(context: Context) = checkNotNull(context.getDrawable(logo)).mutate().also { drawable ->
		tint?.let { drawable.setTint(context.getColor(it)) }
	}
}

private fun Mark.splash(name: String, image: Bitmap? = null): SplashIdentity {
	val color = when (this) {
		Mark.Iris -> R.color.yugen_iris
		Mark.Ocean -> R.color.yugen_ocean
		Mark.Jade -> R.color.yugen_jade
		Mark.Rose -> R.color.yugen_rose
		Mark.Ember -> R.color.yugen_ember
		else -> null
	}
	val logo = if (this == Mark.Original || color != null) R.drawable.ic_yugen_logo else icon
	return SplashIdentity(name, logo, image, color)
}

internal fun android.app.Activity.splashIdentity(): SplashIdentity {
	val active = currentLauncher()
	val prefs = getSharedPreferences("launcher", Context.MODE_PRIVATE)
	if (intent.getBooleanExtra("yugen.custom", false) && prefs.contains("customLabel")) {
		val image = BitmapFactory.decodeFile(File(noBackupFilesDir, "shortcut.png").path)
		val fallback = Mark.entries.find { it.name == prefs.getString("customMark", null) } ?: active.mark
		return fallback.splash(prefs.getString("customLabel", null) ?: active.title(), image)
	}
	return active.mark.splash(active.title())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LauncherAppearance(shape: Shape) {
	val ctx = LocalContext.current
	var active by remember { mutableStateOf(ctx.currentLauncher()) }
	var open by remember { mutableStateOf(false) }
	ActionSettingsItem("App name and icon", { open = true }, subtitle = "${active.title()} · ${active.mark}",
		shape = shape, icon = R.drawable.ic_appearance)
	if (!open) return
	val scope = rememberCoroutineScope()
	val file = remember { File(ctx.noBackupFilesDir, "shortcut.png") }
	val prefs = remember { ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE) }
	var follow by remember { mutableStateOf(prefs.getBoolean("follow", true)) }
	var followIcon by remember { mutableStateOf(prefs.getBoolean("followIcon", true)) }
	val getsu = prefs.getBoolean("getsu", false)
	val theme = themeName(getsu)
	var name by remember { mutableStateOf(prefs.getString("customLabel", "Yugen").orEmpty()) }
	var photo by remember { mutableStateOf(BitmapFactory.decodeFile(file.path)) }
	var custom by remember { mutableStateOf(false) }
	var choice by remember { mutableStateOf(active) }
	var loading by remember { mutableStateOf(false) }
	val shortcuts = remember { ctx.getSystemService(ShortcutManager::class.java) }
	fun notice(message: String) = Toast.makeText(ctx, message, Toast.LENGTH_LONG).show()
	val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
		if (uri?.scheme == "content") scope.launch {
			loading = true
			try {
				photo = withContext(Dispatchers.IO) {
					val request = ImageRequest.Builder(ctx).data(uri).size(512).allowHardware(false).build()
					val image = checkNotNull(SingletonImageLoader.get(ctx).execute(request).image).toBitmap()
					val side = minOf(image.width, image.height)
					Bitmap.createScaledBitmap(Bitmap.createBitmap(image, (image.width-side)/2, (image.height-side)/2, side, side), 256, 256, true)
				}
			} catch (e: CancellationException) { throw e }
			catch (_: Exception) { notice("Couldn’t read this picture.") }
			finally { loading = false }
		}
	}
	val previews = remember { Mark.entries.associateWith { ctx.getDrawable(it.icon)!!.toBitmap(192, 192) } }
	ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
		Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 22.dp)
			.padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
			Text("App name and icon", style = MaterialTheme.typography.titleLarge)
			Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				FilterChip(!custom, { custom = false }, { Text("App drawer") })
				FilterChip(custom, { custom = true }, { Text("Custom shortcut") })
			}
			if (!custom) {
				FilterChip(followIcon, { followIcon = true; choice = choice.copy(mark = themeMark(getsu)) }, { Text("Icon follows theme") })
				Mark.entries.chunked(4).forEach { group ->
					Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
						group.forEach { mark ->
							Surface(onClick = { followIcon = false; choice = choice.copy(mark = mark) }, modifier = Modifier.weight(1f),
								shape = MaterialTheme.shapes.large,
								color = if (!followIcon && choice.mark == mark) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest) {
								Column(Modifier.padding(vertical = 10.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
									Image(previews.getValue(mark).asImageBitmap(), null, Modifier.size(52.dp))
									Text(mark.name, style = MaterialTheme.typography.labelMedium)
								}
							}
						}
					}
				}
				(listOf(null) + Label.entries).forEach { label ->
					val option = choice.copy(label = label ?: theme)
					val selected = if (label == null) follow else !follow && choice == option
					Surface(onClick = { follow = label == null; choice = option }, shape = MaterialTheme.shapes.medium) {
						Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
							RadioButton(selected, null)
							Text(if (label == null) "Follow theme" else option.title(), Modifier.padding(start = 12.dp))
						}
					}
				}
				Text("Your launcher may take a moment to refresh. Themed icons can override colors.", style = MaterialTheme.typography.bodySmall)
				Button({
					try { ctx.changeLauncher(choice); prefs.edit().putBoolean("follow", follow).putBoolean("followIcon", followIcon).apply(); active = ctx.currentLauncher(); open = false }
					catch (_: Exception) { notice("Your launcher could not apply this change.") }
				}, Modifier.fillMaxWidth(), enabled = choice != active || followIcon != prefs.getBoolean("followIcon", true) || follow != prefs.getBoolean("follow", true)) { Text("Apply") }
			} else {
				Text("Save a personal home-screen shortcut. The app drawer keeps your selected Yugen icon.", style = MaterialTheme.typography.bodyMedium)
				val bitmap = photo ?: previews.getValue(choice.mark)
				Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
					Image(bitmap.asImageBitmap(), null, Modifier.size(68.dp).clip(CircleShape))
					OutlinedButton({ picker.launch("image/*") }, enabled = !loading) { Text("Choose image") }
					if (photo != null) TextButton({ photo = null }) { Text("Reset") }
				}
				OutlinedTextField(name, { if (it.length <= 40) name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Shortcut name") })
				Button({
					val title = name.trim()
					val image = photo
					loading = true
					scope.launch {
						try {
							withContext(Dispatchers.IO) {
								if (image == null) file.delete() else file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
								prefs.edit().putString("customLabel", title).putString("customMark", choice.mark.name).apply()
							}
							val manager = checkNotNull(shortcuts)
							val shortcut = ShortcutInfo.Builder(ctx, "yugen.custom")
								.setShortLabel(title).setLongLabel(title).setIcon(LauncherIcon.createWithBitmap(bitmap))
								.setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_MAIN).putExtra("yugen.custom", true)).build()
							val ok = if (manager.pinnedShortcuts.any { it.id == shortcut.id }) manager.updateShortcuts(listOf(shortcut))
								else manager.isRequestPinShortcutSupported && manager.requestPinShortcut(shortcut, null)
							if (ok) open = false else notice("Saved. Your launcher couldn’t pin this shortcut.")
						} catch (e: CancellationException) { throw e }
						catch (_: Exception) { notice("Couldn’t apply this shortcut.") }
						finally { loading = false }
					}
				}, Modifier.fillMaxWidth(), enabled = name.isNotBlank() && !loading) { Text("Save and add to home screen") }
			}
		}
	}
}
