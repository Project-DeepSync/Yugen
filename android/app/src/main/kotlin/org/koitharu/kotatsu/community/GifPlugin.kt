package org.koitharu.kotatsu.community

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.MessageDigest

// Pin the reviewed data-only plugin. A file cannot redirect searches to a different server.
internal fun approvedGifPlugin(raw: String): JSONObject? {
	val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
	return if (digest == "d57d15f2889a2fe4eb08a7a2509a0623b85e3f0ed41f081320e3246a90b725f4") JSONObject(raw) else null
}

private fun Context.gifPrefs() = getSharedPreferences("gif_plugins", Context.MODE_PRIVATE)
internal fun Context.selectedGifPlugin() = gifPrefs().run {
	if (getBoolean("external", false)) approvedGifPlugin(getString("manifest", "").orEmpty()) else null
}

@Composable
internal fun GifPluginSettings() {
	val context = LocalContext.current
	val prefs = remember { context.gifPrefs() }
	var plugin by remember { mutableStateOf(approvedGifPlugin(prefs.getString("manifest", "").orEmpty())) }
	var external by remember { mutableStateOf(context.selectedGifPlugin() != null) }
	var error by remember { mutableStateOf(false) }
	val scope = rememberCoroutineScope()
	val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
		if (uri != null) scope.launch {
			val raw = withContext(Dispatchers.IO) {
				runCatching {
					context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
						val buffer = CharArray(4096)
						val count = it.readBlock(buffer)
						String(buffer, 0, count).replace("\r\n", "\n")
					}
				}.getOrNull()
			}
			val parsed = raw?.let(::approvedGifPlugin)
			error = parsed == null
			if (parsed != null) {
				prefs.edit().putString("manifest", raw).apply()
				plugin = parsed
			}
		}
	}
	Surface(Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(24.dp),
		color = MaterialTheme.colorScheme.surfaceContainerLow) {
		Column(Modifier.padding(16.dp)) {
			Text("GIF provider", style = MaterialTheme.typography.titleMedium)
			Text("Searches go to your selected provider. Stickers use KLIPY.", style = MaterialTheme.typography.bodySmall)
			Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				FilterChip(!external, { external = false; prefs.edit().putBoolean("external", false).apply() }, { Text("KLIPY") })
				plugin?.let { p ->
					FilterChip(external, { external = true; prefs.edit().putBoolean("external", true).apply() }, { Text(p.str("name")) })
				}
			}
			if (error) Text("Choose an approved Yugen GIF plugin file.", color = MaterialTheme.colorScheme.error)
			if (plugin == null) FilledTonalButton({ picker.launch(arrayOf("*/*")) }) { Text("Install GIF plugin") }
			else TextButton({ prefs.edit().clear().apply(); plugin = null; external = false }) { Text("Remove " + plugin?.str("name")) }
		}
	}
}

private fun java.io.Reader.readBlock(buffer: CharArray): Int {
	var count = 0
	while (count < buffer.size) {
		val n = read(buffer, count, buffer.size - count)
		if (n < 0) break
		count += n
	}
	return count
}
