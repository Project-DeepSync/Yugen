package org.koitharu.kotatsu.community

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import org.koitharu.kotatsu.main.ui.nav.rememberAnyDrawablePainter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject
import org.koitharu.kotatsu.R

private suspend fun CommunitySession.fetch(path: String, method: String = "GET", data: JSONObject? = null) =
	withContext(Dispatchers.IO) { JSONObject(CommunityClient(server, token).request(path, method, data)) }

@Composable
private fun ProfileGroup(title: String, icon: Int, content: @Composable ColumnScope.() -> Unit) {
	val colors = MaterialTheme.colorScheme
	Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
		Row(Modifier.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			Icon(painterResource(icon), null, Modifier.size(18.dp), tint = colors.primary)
			Text(title, style = MaterialTheme.typography.titleSmall, color = colors.primary)
		}
		Surface(shape = RoundedCornerShape(22.dp), color = colors.surfaceContainerLow) {
			Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), content = content)
		}
	}
}

@Composable
private fun ProfileSwitch(label: String, checked: Boolean, enabled: Boolean, hint: String? = null, change: (Boolean) -> Unit) {
	Row(Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = change).padding(vertical = 12.dp),
		verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
		Column(Modifier.weight(1f)) {
			Text(label, style = MaterialTheme.typography.bodyLarge)
			if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
		}
		Switch(checked, onCheckedChange = null, enabled = enabled)
	}
}

private data class SavedProfile(
	val displayName: String,
	val bio: String,
	val replies: Boolean,
	val mentions: Boolean,
	val discoverable: Boolean,
)

@Composable
internal fun ProfilePreferences(
	account: String, avatar: String, provider: String, status: String, uploading: Boolean, photoError: String,
	profileOptions: JSONObject?, onPhoto: () -> Unit, onQuotes: () -> Unit, onSignOut: () -> Unit,
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val c = MaterialTheme.colorScheme
	var name by rememberSaveable { mutableStateOf(account) }
	var username by rememberSaveable(account) { mutableStateOf("") }
	var pronouns by rememberSaveable(account) { mutableStateOf("") }
	var identity by remember(account) { mutableStateOf<JSONObject?>(null) }
	val normalized = username.trim().removePrefix("@").lowercase(java.util.Locale.ROOT)
	val invalid = normalized.isNotEmpty() && !normalized.matches(Regex("[a-z0-9_]{3,24}"))
	val identityChanged = identity?.let { normalized != it.str("username") || pronouns.trim() != it.str("pronouns") } == true
	var bio by rememberSaveable { mutableStateOf("") }
	var prefs by remember { mutableStateOf<JSONObject?>(null) }
	var original by remember { mutableStateOf<SavedProfile?>(null) }
	var busy by remember { mutableStateOf(false) }
	var problem by remember { mutableStateOf("") }
	var showBlocked by rememberSaveable { mutableStateOf(false) }
	var confirmLogout by remember { mutableStateOf(false) }
	val enabled = !busy && !uploading
	fun values(n: String, b: String, obj: JSONObject) = SavedProfile(
		n, b, obj.optBoolean("replies"), obj.optBoolean("mentions"), obj.optBoolean("discoverable"),
	)
	fun runAction(block: suspend CommunitySession.() -> Unit) {
		if (!enabled) return
		busy = true
		scope.launch {
			try {
				problem = ""
				val session = CommunityPrefs.loadSession(context) ?: error("Sign in first.")
				session.block()
			} catch (e: CancellationException) { throw e }
			catch (e: Exception) { problem = e.message ?: "Couldn’t reach Community. Please try again." }
			finally { busy = false }
		}
	}
	fun load() = runAction {
		val profile = fetch("users/me")
		val settings = fetch("forum/preferences")
		identity = try { fetch("forum/profile/identity") } catch (e: CommunityError) {
			if (e.status != 404) throw e
			null
		}
		username = identity?.str("username").orEmpty()
		pronouns = identity?.str("pronouns").orEmpty()
		name = profile.str("pseudo")
		bio = profile.str("bio")
		original = values(name, bio, settings)
		prefs = settings
	}
	LaunchedEffect(Unit) { load() }
	val initialBanner = profileOptions?.str("banner").orEmpty()
	var banner by remember(initialBanner) { mutableStateOf(initialBanner) }
	var savedBanner by remember(initialBanner) { mutableStateOf(initialBanner) }
	val upload = rememberCommunityUpload()
	val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
		if (uri != null) runAction { banner = upload(CommunityClient(server,token),uri) }
	}
	val changed = identityChanged || banner != savedBanner || prefs?.let { values(name, bio, it) != original } == true
	Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
		Column(Modifier.weight(1f).fillMaxWidth().nestedScroll(rememberNestedScrollInteropConnection())
			.padding(horizontal = 16.dp).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
			.verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
			verticalArrangement = Arrangement.spacedBy(20.dp)) {
			Surface(shape = RoundedCornerShape(24.dp), color = c.surfaceContainer) {
				Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
					if (profileOptions != null) {
						Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(16.dp)).background(c.surfaceContainerHigh)
							.clickable(enabled=enabled){picker.launch("image/*")},contentAlignment=Alignment.Center) {
							if(banner.isNotEmpty()) AsyncImage(CommunityPrefs.serverUrl(context)+banner,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
							Surface(shape=CircleShape,color=c.surface.copy(alpha=.9f)) {
								Row(Modifier.padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
									Icon(rememberAnyDrawablePainter(R.drawable.ic_images),null,Modifier.size(20.dp))
									Spacer(Modifier.width(8.dp))
									Text(if(banner.isEmpty())"Add profile banner" else "Change banner",style=MaterialTheme.typography.labelLarge)
								}
							}
							if(banner.isNotEmpty()) Box(Modifier.align(Alignment.TopEnd).background(c.surface,CircleShape)) {
								ProfileIcon(R.drawable.ic_close,"Remove banner"){if(enabled) banner=""}
							}
						}
					}
					Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
						Box(Modifier.clickable(enabled = enabled, onClick = onPhoto)) {
							AvatarBadge(name.ifBlank { account }, avatar, 60)
							Surface(Modifier.align(Alignment.BottomEnd), shape = CircleShape, color = c.primary) {
								Icon(painterResource(R.drawable.ic_edit), "Change profile picture", Modifier.padding(5.dp).size(14.dp))
							}
						}
						Column(Modifier.weight(1f)) {
							Text(name.ifBlank { account }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
								maxLines = 1, overflow = TextOverflow.Ellipsis)
							Text(status.ifBlank { "Signed in via " + provider.ifBlank { "email" } },
								style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
						}
					}
					if (uploading || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
					if (photoError.isNotBlank()) Text(photoError, color = c.error)
					if (prefs != null) {
						OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), enabled = enabled,
							label = { Text("Display name") }, singleLine = true, shape = RoundedCornerShape(16.dp))
						if (identity != null) {
							OutlinedTextField(username, { username = it.removePrefix("@").take(24) }, Modifier.fillMaxWidth(),
								enabled = enabled, singleLine = true, isError = invalid, prefix = { Text("@") },
								label = { Text("Username") }, shape = RoundedCornerShape(16.dp),
								supportingText = { Text(if (invalid) "Use 3–24 letters (a–z), numbers or underscores." else "Public handle for search and mentions. Optional.") })
							OutlinedTextField(pronouns, { pronouns = it.take(32) }, Modifier.fillMaxWidth(),
								enabled = enabled, singleLine = true, label = { Text("Pronouns") },
								placeholder = { Text("e.g. they/them") }, shape = RoundedCornerShape(16.dp),
								supportingText = { Text("Shown on your profile. Leave blank to hide.") })
						}
						OutlinedTextField(bio, { bio = it.take(300) }, Modifier.fillMaxWidth(), enabled = enabled,
							label = { Text("Bio") }, placeholder = { Text("What are you reading or watching?") },
							minLines = 2, maxLines = 5, shape = RoundedCornerShape(16.dp))
					}
					if (problem.isNotEmpty() && prefs == null) {
						Text(problem, color = c.error)
						OutlinedButton(onClick = { load() }) { Text("Try again") }
					}
				}
			}
			prefs?.let { settings ->
				fun update(key: String, flag: Boolean) { prefs = JSONObject(settings.toString()).put(key, flag) }
				ProfileGroup("Notifications", R.drawable.ic_notification) {
					CommunityAlertSwitch()
					HorizontalDivider(color = c.outlineVariant.copy(alpha = .4f))
					ProfileSwitch("Replies to me", settings.optBoolean("replies"), enabled) { update("replies", it) }
					HorizontalDivider(color = c.outlineVariant.copy(alpha = .4f))
					ProfileSwitch("Mentions", settings.optBoolean("mentions"), enabled) { update("mentions", it) }
				}
				ProfileGroup("Privacy", R.drawable.ic_shield) {
					ProfileSwitch("Discoverable", settings.optBoolean("discoverable"), enabled,
						"Let people find and mention you") { update("discoverable", it) }
					HorizontalDivider(color = c.outlineVariant.copy(alpha = .4f))
					val blocked = settings.optJSONArray("blocked") ?: org.json.JSONArray()
					Row(Modifier.fillMaxWidth().clickable(enabled = blocked.length() > 0) { showBlocked = !showBlocked }
						.heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
						Text("Blocked members", Modifier.weight(1f))
						Text(blocked.length().toString(), color = c.onSurfaceVariant)
						if (blocked.length() > 0) Icon(painterResource(if (showBlocked) R.drawable.ic_expand_more else R.drawable.ic_chevron_right),
							if (showBlocked) "Collapse" else "Expand")
					}
					if (showBlocked) repeat(blocked.length()) { i ->
						val member = blocked.getJSONObject(i)
						Row(verticalAlignment = Alignment.CenterVertically) {
							Text(member.str("pseudo"), Modifier.weight(1f))
							TextButton(enabled = enabled, onClick = {
								runAction {
									fetch("forum/blocks/" + member.getLong("id"), "DELETE")
									blocked.remove(i)
									prefs = JSONObject(settings.toString())
								}
							}) { Text("Unblock") }
						}
					}
				}
			}
			Surface(onClick = onQuotes, shape = RoundedCornerShape(20.dp), color = c.surfaceContainerLow) {
				Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(12.dp)) {
					Icon(painterResource(R.drawable.ic_images), null, Modifier.size(22.dp))
					Text("My quote cards", Modifier.weight(1f))
					Icon(painterResource(R.drawable.ic_chevron_right), null)
				}
			}
			TextButton(onClick = { confirmLogout = true }, enabled = enabled, modifier = Modifier.align(Alignment.CenterHorizontally)) {
				Text("Sign out on this device", color = c.error)
			}
		}
		if (problem.isNotBlank() && prefs != null) Text(problem, Modifier.padding(12.dp), color = c.error)
		if (changed) Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
			TextButton(enabled = enabled, onClick = {
				val initial = original ?: return@TextButton
				username = identity?.str("username").orEmpty()
				pronouns = identity?.str("pronouns").orEmpty()
				banner = savedBanner
				name = initial.displayName
				bio = initial.bio
				prefs = JSONObject(prefs.toString()).put("replies", initial.replies).put("mentions", initial.mentions).put("discoverable", initial.discoverable)
				problem = ""
			}) { Text("Reset") }
			Button(modifier = Modifier.weight(1f), enabled = enabled && !invalid && name.isNotBlank(), onClick = {
				val current = prefs ?: return@Button
				runAction {
					if (identityChanged) {
						identity = fetch("forum/profile/identity", "PUT", JSONObject().put("username", normalized).put("pronouns", pronouns.trim()))
						username = identity?.str("username").orEmpty()
						pronouns = identity?.str("pronouns").orEmpty()
					}
					if (profileOptions != null && banner != savedBanner) {
						val updatedOptions = JSONObject(profileOptions.toString()).put("banner",banner)
						fetch("forum/profile/showcase", "PUT", updatedOptions)
						savedBanner = banner
					}
					fetch("forum/preferences", "PUT", current)
					val saved = fetch("users/me", "PATCH", JSONObject().put("pseudo", name.trim()).put("bio", bio))
					val updated = saved.getString("pseudo")
					bio = saved.str("bio")
					CommunityPrefs.saveSession(context, copy(name = updated))
					name = updated
					original = values(updated, bio, current)
					android.widget.Toast.makeText(context, "Changes saved", android.widget.Toast.LENGTH_SHORT).show()
				}
			}) { Text(if (busy) "Saving…" else "Save changes") }
		}
	}
	if (confirmLogout) AlertDialog(onDismissRequest = { confirmLogout = false }, title = { Text("Sign out of Community?") },
		text = { Text("This signs you out on this device. Unsaved changes will be lost.") },
		confirmButton = { TextButton(onClick = { confirmLogout = false; onSignOut() }) { Text("Sign out", color = c.error) } },
		dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Cancel") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StarReview(workId: Long, userId: Long, title: String, close: () -> Unit) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val media = rememberDraftMedia()
	var rating by remember { mutableIntStateOf(0) }
	var draft by remember { mutableStateOf("") }
	var existing by remember { mutableStateOf<JSONObject?>(null) }
	var confirm by remember { mutableStateOf(false) }
	var busy by remember { mutableStateOf(false) }
	var problem by remember { mutableStateOf("") }
	var loaded by remember { mutableStateOf(false) }
	fun act(block: suspend CommunitySession.() -> Unit) {
		if (busy) return
		busy = true
		scope.launch {
			try {
				problem = ""
				val session = CommunityPrefs.loadSession(context) ?: error("Sign in to review.")
				session.block()
			} catch (e: CancellationException) { throw e }
			catch (e: Exception) { problem = e.message.orEmpty() }
			finally { busy = false }
		}
	}
	LaunchedEffect(workId, userId) {
		if (userId > 0 && workId > 0) act {
			val rows = fetch("works/$workId/reviews").getJSONArray("items")
			existing = (0 until rows.length()).map { rows.getJSONObject(it) }.firstOrNull { it.optLong("user_id") == userId }
			rating = existing?.optInt("rating") ?: 0
			draft = existing?.str("body").orEmpty()
			loaded = true
		}
	}
	ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
		Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp)) {
			Text("Rate and review", style = MaterialTheme.typography.titleLarge)
			Text(title, style = MaterialTheme.typography.bodyMedium)
			if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
			if (problem.isNotBlank()) Text(problem, color = MaterialTheme.colorScheme.error)
			if (userId == 0L) Text("Sign in under Settings → Community profile to review.")
			Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
				for (i in 1..5) IconButton(enabled = loaded && !busy, onClick = { rating = i }) {
					Icon(painterResource(R.drawable.ic_star_rate), "$i stars", Modifier.size(32.dp),
						tint = if (i <= rating) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
				}
			}
			KeyboardMedia(media) {
				MentionField(draft, { draft = it }, Modifier.fillMaxWidth().then(media.receiver()), enabled = loaded && !busy, outlined = true,
					label = { Text("Review (optional)") }, minLines = 2, maxLines = 5)
			}
			Row(verticalAlignment = Alignment.CenterVertically) { MediaTools(media) { draft += it } }
			Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
				if (existing != null) TextButton(enabled = !busy, onClick = { confirm = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
				Button(enabled = loaded && !busy && rating > 0 && !media.uploading, onClick = {
					act {
						val old = existing
						fetch("works/$workId/reviews", "PUT", JSONObject().put("rating", rating)
							.put("title", old?.str("title").orEmpty()).put("body", media.body(draft)).put("spoiler", old?.optInt("spoiler") == 1))
						close()
					}
				}) { Text(if (existing == null) "Submit rating" else "Update review") }
			}
		}
	}
	if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Delete your review?") },
		text = { Text("This also removes its replies.") }, confirmButton = {
			TextButton(onClick = { confirm = false; act { fetch("forum/reviews/" + existing!!.getLong("id"), "DELETE"); close() } }) { Text("Delete") }
		}, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}

@Composable
internal fun CommunityAlertSwitch() {
	val context = LocalContext.current
	var enabled by remember { mutableStateOf(CommunityAlertWorker.enabled(context)) }
	var denied by remember { mutableStateOf(false) }
	fun change(value: Boolean) {
		CommunityAlertWorker.enable(context, value)
		enabled = value
		denied = false
	}
	val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
		if (it) change(true) else denied = true
	}
	androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
		enabled = CommunityAlertWorker.enabled(context)
		denied = enabled && !androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
	}
	ProfileSwitch("Phone notifications", enabled, true,
		"Check for messages and Community alerts every 15 minutes. Android may delay checks.") {
		when {
			!it -> change(false)
			androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled() -> change(true)
			android.os.Build.VERSION.SDK_INT >= 33 -> permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
			else -> denied = true
		}
	}
	if (denied) TextButton({
		context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
			.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
	}) { Text("Allow notifications in Android settings") }
}
