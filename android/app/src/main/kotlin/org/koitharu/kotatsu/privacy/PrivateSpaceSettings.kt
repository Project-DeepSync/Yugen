package org.koitharu.kotatsu.privacy

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.settings.compose.SettingsItem

private val secureDialog = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)

@Composable
internal fun PrivateSpaceSettings(settings: AppSettings, spaces: PrivateSpace, enabled: Boolean, shape: Shape, lock: () -> Unit) {
	var show by remember { mutableStateOf(false) }
	val inside = settings.inPrivateSpace
	SettingsItem(
		title = androidx.compose.ui.res.stringResource(R.string.private_space_title), shape = shape, icon = R.drawable.ic_lock,
		subtitle = when {
			inside -> "Private library · Move titles and categories"
			enabled -> "Lock Yugen to switch spaces"
			else -> androidx.compose.ui.res.stringResource(R.string.private_space_summary)
		},
		onClick = { show = true },
	)
	if (!show) return
	var setup by remember { mutableStateOf(!enabled) }
	var moving by remember { mutableStateOf(false) }
	when {
		setup -> PinSetup(settings, spaces, { show = false }) { show = false; lock() }
		moving && inside -> MoveDialog(spaces) { moving = false }
		else -> AlertDialog(
			onDismissRequest = { show = false }, properties = secureDialog,
			title = { Text("Private Space") },
			text = {
				Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
					Text(if (inside) "Private history and favourites stay on this device. Downloads, accounts and online activity can still be visible outside this space."
						else "Unlock with your private PIN to manage private titles, categories and history.")
					if (inside) {
						FilledTonalButton(onClick = { moving = true }) { Text("Move titles or categories") }
						TextButton(onClick = { setup = true }) { Text("Change PINs") }
					}
				}
			},
			confirmButton = { Button(onClick = { show = false; lock() }) { Text("Lock now") } },
			dismissButton = { TextButton(onClick = { show = false }) { Text("Close") } },
		)
	}
}

@Composable
private fun PinSetup(settings: AppSettings, spaces: PrivateSpace, close: () -> Unit, saved: () -> Unit) {
	val scope = rememberCoroutineScope()
	var normal by remember { mutableStateOf("") }
	var privatePin by remember { mutableStateOf("") }
	var confirm by remember { mutableStateOf("") }
	var again by remember { mutableStateOf("") }
	var current by remember { mutableStateOf("") }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf("") }
	val verify = settings.isAppPasswordSet
	AlertDialog(
		properties = secureDialog, onDismissRequest = { if (!busy) close() },
		title = { Text(if (settings.hasPrivateSpace) "Change PINs" else "Set up Private Space") },
		text = {
			Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
				Text("Choose two different PINs of 6–24 digits. They replace your current unlock method. There is no PIN recovery.")
				if (verify) PinField(if (settings.hasPrivateSpace) "Current private PIN" else "Current PIN", current, !busy) { current = it }
				PinField("Normal PIN", normal, !busy) { normal = it }
				PinField("Confirm normal PIN", confirm, !busy) { confirm = it }
				PinField("Private PIN", privatePin, !busy) { privatePin = it }
				PinField("Confirm private PIN", again, !busy) { again = it }
				if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
				if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
			}
		},
		confirmButton = {
			Button(enabled = !busy, onClick = {
				error = when {
					normal.length < 6 || privatePin.length < 6 -> "Use at least 6 digits per PIN."
					normal == privatePin -> "The two PINs must be different."
					normal != confirm || privatePin != again -> "Check both PIN confirmations."
					else -> ""
				}
				if (error.isNotEmpty()) return@Button
				busy = true
				scope.launch {
					try {
						val ok = withContext(Dispatchers.Default) {
							val valid = !verify || if (settings.hasPrivateSpace) spaces.checkPin(current) == true
								else settings.verifyAppPassword(current)
							if (valid) spaces.configure(normal, privatePin)
							valid
						}
						if (ok) saved() else error = "Current PIN is incorrect."
					} catch (e: CancellationException) { throw e }
					catch (_: Exception) { error = "Unable to save PINs. Try again." }
					finally { busy = false }
				}
			}) { Text("Save and lock") }
		},
		dismissButton = { TextButton(enabled = !busy, onClick = close) { Text("Cancel") } },
	)
}

@Composable
private fun PinField(label: String, pin: String, enabled: Boolean, onEdit: (String) -> Unit) {
	OutlinedTextField(pin, { onEdit(it.filter { digit -> digit in '0'..'9' }.take(24)) },
		enabled = enabled, singleLine = true, label = { Text(label) }, shape = RoundedCornerShape(14.dp),
		keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
		visualTransformation = PasswordVisualTransformation())
}

@Composable
private fun MoveDialog(spaces: PrivateSpace, close: () -> Unit) {
	var toPrivate by remember { mutableStateOf(true) }
	var revision by remember { mutableIntStateOf(0) }
	var choices by remember(toPrivate, revision) { mutableStateOf<List<SpaceEntry>?>(null) }
	var query by remember { mutableStateOf("") }
	var picked by remember { mutableStateOf<SpaceEntry?>(null) }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf("") }
	val scope = rememberCoroutineScope()
	val source = if (toPrivate) spaces.normal else spaces.library
	val destination = if (toPrivate) spaces.library else spaces.normal
	LaunchedEffect(source, revision) {
		try { choices = withContext(Dispatchers.IO) { source.transferChoices() } }
		catch (e: CancellationException) { throw e }
		catch (_: Exception) { error = "Unable to open this library." }
	}
	AlertDialog(
		onDismissRequest = { if (!busy) close() }, properties = secureDialog,
		title = { Text("Move between spaces") },
		text = {
			Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					FilterChip(toPrivate, { toPrivate = true; error = "" }, { Text("To private") })
					FilterChip(!toPrivate, { toPrivate = false; error = "" }, { Text("To normal") })
				}
				OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Search titles and categories") })
				if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
				val results = choices.orEmpty().filter { it.name.contains(query, ignoreCase = true) }
				if (choices == null && error.isEmpty()) LinearProgressIndicator()
				else if (results.isEmpty()) Text("No matching favourites or history.")
				LazyColumn(Modifier.heightIn(max = 340.dp)) {
					items(results) { entry ->
						Row(Modifier.fillMaxWidth().clickable { picked = entry }.padding(vertical = 12.dp),
							verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
							Icon(painterResource(if (entry.category) R.drawable.ic_label else R.drawable.ic_book_page),
								if (entry.category) "Category" else "Title", Modifier.size(20.dp))
							Text(entry.name, style = MaterialTheme.typography.bodyMedium)
						}
					}
				}
			}
		},
		confirmButton = { TextButton(onClick = close) { Text("Done") } },
	)
	picked?.let { entry ->
		AlertDialog(properties = secureDialog, onDismissRequest = { if (!busy) picked = null },
			title = { Text(if (toPrivate) "Move to Private Space?" else "Make visible in normal space?") },
			text = {
				Column {
					Text(entry.name, style = MaterialTheme.typography.titleMedium)
					if (entry.category) Text("Includes all titles and subcategories.")
					Text("Moves these titles out of all source categories, along with their history, bookmarks and stats. Local update alerts are cleared. Existing downloads and external copies are unchanged.")
					if (busy) LinearProgressIndicator()
				}
			},
			confirmButton = {
				Button(enabled = !busy, onClick = {
					busy = true
					scope.launch {
						try {
							withContext(Dispatchers.IO) { moveLibraryEntry(source, destination, entry) }
							error = ""
							revision++
						} catch (e: CancellationException) { throw e }
						catch (_: Exception) { error = "Move incomplete. Check for progress in both spaces. The original was kept." }
						finally { busy = false; picked = null }
					}
				}) { Text("Move") }
			},
			dismissButton = { TextButton(enabled = !busy, onClick = { picked = null }) { Text("Cancel") } },
		)
	}
}
