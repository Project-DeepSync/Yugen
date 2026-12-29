package org.koitharu.kotatsu.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.koitharu.kotatsu.R

@Composable
internal fun AdminBadge() {
	val c = MaterialTheme.colorScheme
	Surface(Modifier.padding(start = 6.dp), shape = RoundedCornerShape(7.dp),
		color = c.primary.copy(alpha = .14f), contentColor = c.primary) {
		Row(Modifier.padding(horizontal = 6.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
			Icon(painterResource(R.drawable.ic_shield), null, Modifier.size(14.dp))
			Text(" Admin", style = MaterialTheme.typography.labelSmall)
		}
	}
}

@Composable
internal fun EditCommunityText(path: String, message: JSONObject? = null, close: () -> Unit, saved: () -> Unit) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	var draft by remember(path, message) { mutableStateOf(message) }
	var error by remember { mutableStateOf("") }
	var busy by remember { mutableStateOf(false) }
	val endpoint = if (message != null) path else "forum/edit/" +
		if (path.startsWith("comments/")) "chapter-$path" else path.removePrefix("forum/")
	LaunchedEffect(endpoint) {
		if (message == null) try { draft = context.communityRequest(endpoint) }
		catch (e: CancellationException) { throw e }
		catch (e: Exception) { error = e.message ?: "Couldn’t open editor" }
	}
	val original = draft
	var body by remember(original) { mutableStateOf(original?.str("body").orEmpty()) }
	var title by remember(original) { mutableStateOf(original?.str("title").orEmpty()) }
	val hasTitle = original?.has("title") == true
	val limit = original?.optInt("limit", 2000) ?: 2000
	val post = path.startsWith("forum/posts/")
	val changed = original != null && (body != original.str("body") || title != original.str("title"))
	AlertDialog(
		onDismissRequest = { if (!busy) close() },
		title = { Text(if (message != null) "Edit message" else if (post) "Edit post" else "Edit text") },
		text = {
			Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
				if (original == null && error.isBlank()) LinearProgressIndicator(Modifier.fillMaxWidth())
				if (original != null) {
					if (hasTitle) OutlinedTextField(title, { title = it.take(300) }, label = { Text("Title") },
						shape = RoundedCornerShape(16.dp), singleLine = true, enabled = !busy)
					OutlinedTextField(body, { body = it }, label = { Text(if (message != null) "Message" else "Text") },
						shape = RoundedCornerShape(16.dp), minLines = 3, maxLines = 8, enabled = !busy,
						isError = body.length > limit, supportingText = { Text("${body.length} / $limit") })
				}
				if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
			}
		},
		confirmButton = {
			Button(enabled = changed && !busy && body.length <= limit && (if (post) title.isNotBlank() else body.isNotBlank()),
				onClick = {
					busy = true
					scope.launch {
						try {
							val payload = JSONObject().put("body", body)
							if (hasTitle) payload.put("title", title)
							if (message != null) payload.put("messageId", message.getLong("id"))
							context.communityRequest(endpoint, "PATCH", payload)
							close()
							saved()
						} catch (e: CancellationException) { throw e }
						catch (e: Exception) { error = e.message ?: "Couldn’t save changes" }
						finally { busy = false }
					}
				}) { Text(if (busy) "Saving…" else "Save") }
		},
		dismissButton = { TextButton(close, enabled = !busy) { Text("Cancel") } },
	)
}

private data class ModAction(val label: String, val detail: String, val path: String, val body: JSONObject? = null)

@Composable
internal fun CommunityAdmin(back: () -> Unit) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val c = MaterialTheme.colorScheme
	var data by remember { mutableStateOf<JSONObject?>(null) }
	var action by remember { mutableStateOf<ModAction?>(null) }
	var error by remember { mutableStateOf("") }
	var busy by remember { mutableStateOf(false) }
	var refresh by remember { mutableIntStateOf(0) }
	var tab by remember { mutableStateOf("Reports") }
	LaunchedEffect(refresh) {
		error = ""
		try { data = context.communityRequest("forum/admin") }
		catch (e: CancellationException) { throw e }
		catch (e: Exception) { error = e.message ?: "Couldn’t load admin panel" }
	}
	Column(Modifier.fillMaxSize().navigationBarsPadding()) {
		ProfileBar("Admin panel", back) { TextButton({ refresh++ }) { Text("Refresh") } }
		if (error.isNotBlank()) Text(error, Modifier.padding(16.dp), color = c.error)
		val panel = data
		if (panel == null) {
			if (error.isBlank()) LinearProgressIndicator(Modifier.fillMaxWidth())
			return@Column
		}
		val reports = panel.rows("reports")
		val bans = panel.rows("bans")
		LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
			item {
				Surface(shape = RoundedCornerShape(22.dp), color = c.primary.copy(alpha = .1f)) {
					Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
						for (key in listOf("members", "posts", "replies")) Column(horizontalAlignment = Alignment.CenterHorizontally) {
							Text(panel.optInt(key).toString(), style = MaterialTheme.typography.headlineSmall, color = c.primary)
							Text(key, style = MaterialTheme.typography.labelMedium)
						}
					}
				}
			}
			item { ProfileTabs(listOf("Reports","Bans","Settings"), tab) { tab = it } }
			when (tab) {
				"Reports" -> {
					if (reports.isEmpty()) item { Text("No open reports", color = c.onSurfaceVariant) }
					items(reports) { report ->
						val kind = report.str("kind")
						val id = report.optLong("target_id")
						val author = report.str("author")
						val cid = report.optLong("community_id")
						val uid = report.optLong("authorId")
						val preview = report.str("preview")
						Surface(shape = RoundedCornerShape(20.dp), color = c.surfaceContainer) {
							Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
								Text("${author.ifBlank { "Unavailable" }} · $kind", style = MaterialTheme.typography.titleSmall)
								Text(report.str("reason"), color = c.primary)
								if (preview.isNotBlank()) Text(preview, style = MaterialTheme.typography.bodyMedium)
								Row {
									TextButton({ action = ModAction("Resolve report", "Close this report and leave the content unchanged.",
										"forum/admin/reports/${report.str("queue")}/${report.getLong("id")}") }) { Text("Resolve") }
									if (uid > 0) TextButton({ action = ModAction("Remove content", "$author · $preview",
										if (kind == "chapter-comments") "comments/$id" else "forum/$kind/$id") }) { Text("Remove", color = c.error) }
									if (cid > 0 && uid > 0) TextButton({ action = ModAction("Ban member", "Prevent $author from posting in this community.",
										"forum/communities/$cid/bans/$uid", JSONObject().put("banned", true)) }) { Text("Ban", color = c.error) }
								}
							}
						}
					}
				}
				"Bans" -> {
					if (bans.isEmpty()) item { Text("No active bans", color = c.onSurfaceVariant) }
					items(bans) { ban ->
						val name = ban.str("pseudo") + " · " + ban.str("slug")
						Row(verticalAlignment = Alignment.CenterVertically) {
							Text(name, Modifier.weight(1f))
							FilledTonalButton({ action = ModAction("Unban member", name,
								"forum/communities/${ban.getLong("community_id")}/bans/${ban.getLong("user_id")}", JSONObject().put("banned", false)) }) { Text("Unban") }
						}
					}
				}
				else -> item {
					val paused = panel.optBoolean("paused")
					Row(verticalAlignment = Alignment.CenterVertically) {
						Text("Pause new forum posts and replies", Modifier.weight(1f))
						Switch(paused, { value -> action = ModAction(if (value) "Pause posting" else "Resume posting",
							"Applies to all forums. Reading and direct messages stay available.", "forum/admin/settings", JSONObject().put("paused", value)) })
					}
					HorizontalDivider(Modifier.padding(vertical = 16.dp))
					AdminEmojiButton {}
				}
			}
		}
	}
	action?.let { pending ->
		AlertDialog(onDismissRequest = { if (!busy) action = null }, title = { Text(pending.label) },
			text = { Text(pending.detail, maxLines = 10) },
			confirmButton = {
				Button(enabled = !busy, onClick = {
					busy = true
					scope.launch {
						try {
							context.communityRequest(pending.path, if (pending.body == null) "DELETE" else "PUT", pending.body)
							refresh++
						} catch (e: CancellationException) { throw e }
						catch (e: Exception) { error = e.message ?: "Action failed" }
						finally { action = null; busy = false }
					}
				}) { Text(pending.label) }
			}, dismissButton = { TextButton({ action = null }, enabled = !busy) { Text("Cancel") } })
	}
}
