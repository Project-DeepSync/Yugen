package org.koitharu.kotatsu.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.R

internal val CommunityMediaType.discussionFilter: String
	get() = when (this) {
		CommunityMediaType.ANIME -> "Episodes"
		CommunityMediaType.MOVIES -> "Episodes & Movies"
		else -> "Chapters"
	}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewPostSheet(signedIn: Boolean, authMessage: String, close: () -> Unit, select: (String) -> Unit) {
	val colors = MaterialTheme.colorScheme
	ModalBottomSheet(
		onDismissRequest = close,
		sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
		containerColor = colors.surfaceContainerLow,
		contentColor = colors.onSurface,
	) {
		Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp)) {
			Row(verticalAlignment = Alignment.CenterVertically) {
				Text("New post", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
				FilledTonalIconButton(onClick = close) { Icon(painterResource(R.drawable.ic_close), "Close") }
			}
			if (!signedIn) Text(authMessage, color = colors.onSurfaceVariant)
			Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerHigh) {
				Column {
					PostOption(R.drawable.ic_novel_comments, "Discussion", "Start a thread in a community", signedIn) { select("new") }
					HorizontalDivider(Modifier.padding(start = 74.dp), color = colors.outlineVariant.copy(alpha = .45f))
					PostOption(R.drawable.ic_community_poll, "Poll", "Let readers vote on 2–6 choices", signedIn) { select("poll") }
					HorizontalDivider(Modifier.padding(start = 74.dp), color = colors.outlineVariant.copy(alpha = .45f))
					PostOption(R.drawable.ic_images, "Text or image", "Share directly to the feed", signedIn) { select("social") }
				}
			}
		}
	}
}

@Composable
internal fun PostBadge(icon: Int, large: Boolean = false) {
	val accent = when (icon) {
		R.drawable.ic_community_poll -> Color(0xFF55D5B2)
		R.drawable.ic_images -> Color(0xFFFFAD73)
		else -> Color(0xFFAC97FF)
	}
	Surface(shape = RoundedCornerShape(if (large) 15.dp else 12.dp), color = accent, contentColor = Color(0xFF191722)) {
		Icon(painterResource(icon), null, Modifier.padding(if (large) 11.dp else 8.dp).size(if (large) 22.dp else 20.dp))
	}
}

@Composable
private fun PostOption(icon: Int, title: String, detail: String, enabled: Boolean, click: () -> Unit) {
	val c = MaterialTheme.colorScheme
	Surface(onClick = click, enabled = enabled, color = Color.Transparent, contentColor = c.onSurface) {
		Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(14.dp)) {
			PostBadge(icon, large = true)
			Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
				Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
				Text(detail, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
			}
			Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(18.dp), tint = c.onSurfaceVariant)
		}
	}
}

@Composable
internal fun editorColors(fill: Color = Color.Transparent) = TextFieldDefaults.colors(
	focusedContainerColor = fill, unfocusedContainerColor = fill,
	focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
)

@Composable
internal fun AttachmentBar(media: DraftMedia, pick: () -> Unit, append: (String) -> Unit) {
	Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(16.dp),
		modifier = Modifier.fillMaxWidth().padding(8.dp)) {
		Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
			IconButton(onClick = pick, enabled = !media.uploading) {
				Icon(painterResource(R.drawable.ic_images), "Add image", tint = MaterialTheme.colorScheme.primary)
			}
			MediaTools(media, append = append)
		}
	}
}

internal fun List<String>.validPoll() = size in 2..6 && all { it.isNotBlank() && it.length <= 100 } &&
	map { it.trim().lowercase() }.distinct().size == size

@Composable
internal fun PollFields(options: List<String>, update: (List<String>) -> Unit) {
	Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Text("Choices", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
			Text("${options.size} / 6", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
		}
		options.forEachIndexed { index, option ->
			TextField(option, { if (it.length <= 100) update(options.toMutableList().apply { set(index, it) }) },
				Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Choice ${index + 1}") },
				shape = RoundedCornerShape(16.dp), colors = editorColors(MaterialTheme.colorScheme.surfaceContainerHigh),
				leadingIcon = {
					Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
						Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
							Text(('A' + index).toString(), style = MaterialTheme.typography.labelMedium)
						}
					}
				},
				trailingIcon = {
					if (options.size > 2) IconButton(onClick = { update(options.filterIndexed { i, _ -> i != index }) }) {
						Icon(painterResource(R.drawable.ic_close), "Remove option ${index + 1}")
					}
				})
		}
		if (options.size < 6) TextButton(onClick = { update(options + "") }) {
			Icon(painterResource(R.drawable.ic_add), null)
			Text("Add choice")
		}
		if (options.all { it.isNotBlank() } && !options.validPoll()) Text("Use different answers.", color = MaterialTheme.colorScheme.error)
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PollAttachment(options: List<String>, update: (List<String>) -> Unit) {
	var editing by remember { mutableStateOf(false) }
	IconButton(onClick = { editing = true }) {
		Icon(painterResource(R.drawable.ic_community_poll), if (options.isEmpty()) "Add poll" else "Edit poll",
			tint = if (options.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
	}
	if (editing) {
		var draft by remember { mutableStateOf(options.ifEmpty { listOf("", "") }) }
		ModalBottomSheet(onDismissRequest = { editing = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
			Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
				Text("Comment poll", style = MaterialTheme.typography.titleLarge)
				Text("Your comment is the question. Readers can pick one answer.")
				PollFields(draft) { draft = it }
				Row {
					Button(enabled = draft.validPoll(), onClick = { update(draft.map { it.trim() }); editing = false }) { Text("Attach poll") }
					if (options.isNotEmpty()) TextButton(onClick = { update(emptyList()); editing = false }) { Text("Remove poll") }
				}
			}
		}
	}
}

@Composable
internal fun PollResults(initial: JSONObject, api: Api) {
	var poll by remember(initial) { mutableStateOf(initial) }
	val counts = poll.getJSONArray("counts")
	val options = poll.getJSONArray("options")
	val total = (0 until counts.length()).sumOf { counts.getInt(it) }
	val c = MaterialTheme.colorScheme
	Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
		repeat(options.length()) { i ->
			val selected = poll.optInt("choice", -1) == i
			val fraction = counts.getInt(i).toFloat() / total.coerceAtLeast(1)
			Surface(onClick = {
				api("forum/polls/${poll.getLong("id")}/vote", "PUT", JSONObject().put("choice", i)) { poll = it }
			}, shape = MaterialTheme.shapes.medium, color = if (selected) c.primaryContainer else c.surfaceContainerHighest,
				contentColor = if (selected) c.onPrimaryContainer else c.onSurface) {
				Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
					Row(verticalAlignment = Alignment.CenterVertically) {
						Text((if (selected) "✓  " else "") + options.getString(i), Modifier.weight(1f))
						Text("%.0f%%".format(fraction * 100), style = MaterialTheme.typography.labelLarge)
					}
					LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
				}
			}
		}
		Text(if (total == 1) "1 vote" else "$total votes", style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
	}
}
