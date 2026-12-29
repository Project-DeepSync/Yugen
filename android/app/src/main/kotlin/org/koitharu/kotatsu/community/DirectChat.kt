package org.koitharu.kotatsu.community

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.koitharu.kotatsu.R
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private fun JSONObject.localTime() = runCatching {
	LocalDateTime.parse(str("created_at").replace(' ', 'T').removeSuffix("Z"))
		.atZone(ZoneOffset.UTC).withZoneSameInstant(ZoneId.systemDefault())
}.getOrNull()

@Composable
internal fun ChatLine(row: JSONObject, prior: JSONObject?, mine: Boolean, name: String, avatar: String, count: Int, collapsed: Boolean, toggle: () -> Unit, actions: () -> Unit) {
	val context = LocalContext.current
	val c = MaterialTheme.colorScheme
	val time = remember(row) { row.localTime() }
	val previous = remember(prior) { prior?.localTime() }
	val day = time?.toLocalDate() != previous?.toLocalDate()
	val grouped = !day && time != null && previous != null && prior?.optLong("sender") == row.optLong("sender") &&
		Duration.between(previous, time).seconds in 0..299
	if (day && time != null) Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
		HorizontalDivider(Modifier.weight(1f), color = c.outlineVariant.copy(alpha = .4f))
		Text(time.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), Modifier.padding(horizontal = 12.dp),
			color = c.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
		HorizontalDivider(Modifier.weight(1f), color = c.outlineVariant.copy(alpha = .4f))
	}
	Row(Modifier.fillMaxWidth().padding(top = if (grouped) 3.dp else 12.dp), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
		Box(Modifier.width(40.dp)) {
			if (!grouped) Box(Modifier.clickable { openProfile(context, row.optLong("sender")) }) { AvatarBadge(name, avatar, 40) }
		}
		Column(Modifier.weight(1f).combinedClickable(onClick = { if (count > 0) toggle() }, onLongClickLabel = "Message actions", onLongClick = actions)) {
			if (!grouped) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
				Text(name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
					color = if (mine) c.primary else c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
				Text(time?.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)).orEmpty(),
					color = c.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
			}
			CommunityText(row.str("body"), color = c.onSurface, direct = true, onHold = actions)
			if (count > 0) Row(Modifier.clickable(onClick = toggle).padding(vertical=4.dp), verticalAlignment=Alignment.CenterVertically) {
				Icon(painterResource(if (collapsed) R.drawable.ic_chevron_right else R.drawable.ic_expand_more), null, Modifier.size(16.dp), tint=c.primary)
				Text(if (count == 1) "1 reply" else "$count replies", color=c.primary, style=MaterialTheme.typography.labelMedium)
			}
		}
	}
}

@Composable
internal fun ChatComposer(name: String, draft: String, update: (String) -> Unit, media: DraftMedia, busy: Boolean, send: (String) -> Unit) {
	val c = MaterialTheme.colorScheme
	var tools by remember { mutableStateOf(false) }
	var emojis by remember { mutableStateOf(false) }
	var gifs by remember { mutableStateOf(false) }
	val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) media.attach(uri) }
	val message = media.body(draft.trim())
	if (emojis) EmojiPicker({ emojis = false }) {
		if (draft.length + it.length <= 2000) update(draft + it)
		emojis = false
	}
	var stickerMode by remember { mutableStateOf(false) }
	if (gifs) CommunityGifPicker(initialStickers = stickerMode, close = { gifs = false }, files = { gifs = false; picker.launch("image/gif") },
		select = { media.selectGif(it); gifs = false })
	if (message.length > 2000) Text("Shorten by ${message.length - 2000} characters", color = c.error)
	if (media.uploading) LinearProgressIndicator(Modifier.fillMaxWidth())
	if (media.url.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
		CommunityImage(attachmentUrl(LocalContext.current, media.url), Modifier.size(64.dp))
		IconButton(media::clear, enabled = !busy) { Icon(painterResource(R.drawable.ic_close), "Remove attachment") }
	}
	KeyboardMedia(media) {
		Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).background(c.onSurface.copy(alpha = .075f), RoundedCornerShape(28.dp))
			.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
			Box {
				IconButton({ tools = true }, enabled = !busy && !media.uploading) { Icon(painterResource(R.drawable.ic_add), "Attachments") }
				DropdownMenu(tools, { tools = false }, shape = RoundedCornerShape(22.dp)) {
					DropdownMenuItem(text = { Text("Image") }, leadingIcon = { Icon(painterResource(R.drawable.ic_images), null) },
						onClick = { tools = false; picker.launch("image/*") })
					DropdownMenuItem(text = { Text("Search GIFs") }, leadingIcon = { Text("GIF", fontWeight = FontWeight.Bold) },
						onClick = { tools = false; stickerMode = false; gifs = true })
					DropdownMenuItem(text = { Text("Stickers") }, leadingIcon = { Icon(painterResource(R.drawable.ic_yugen_sticker), null) },
						onClick = { tools = false; stickerMode = true; gifs = true })
				}
			}
			BasicTextField(draft, { if (it.length <= 2000) update(it) }, Modifier.weight(1f).then(media.receiver()).padding(vertical = 6.dp),
				enabled = !busy, maxLines = 5, textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.onSurface),
				cursorBrush = SolidColor(c.primary), decorationBox = { input ->
					Box {
						if (draft.isEmpty()) Text("Message @$name", color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
						input()
					}
				})
			IconButton({ emojis = true }, enabled = !busy) { Icon(painterResource(R.drawable.ic_emoji_mood), "Emoji") }
			FilledIconButton({ send(message) }, enabled = !busy && !media.uploading && message.isNotBlank() && message.length <= 2000) {
				Icon(painterResource(R.drawable.ic_arrow_up), "Send")
			}
		}
	}
}

internal data class DirectRow(val item: JSONObject, val depth: Int, val count: Int)

internal fun directRows(messages: List<JSONObject>, collapsed: Set<Long>): List<DirectRow> {
	val ids = messages.mapTo(hashSetOf()) { it.getLong("id") }
	val children = messages.groupBy { row ->
		row.optLong("parent_id").takeIf { it in ids && it < row.getLong("id") } ?: 0L
	}
	val result = ArrayList<DirectRow>()
	val stack = ArrayDeque<Pair<JSONObject, Int>>()
	children[0L].orEmpty().asReversed().forEach { stack.addLast(it to 0) }
	while (stack.isNotEmpty()) {
		val (item, depth) = stack.removeLast()
		val id = item.getLong("id")
		val replies = children[id].orEmpty()
		result.add(DirectRow(item, depth, replies.size))
		if (id !in collapsed) replies.asReversed().forEach { stack.addLast(it to depth + 1) }
	}
	return result.asReversed()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatActions(message: JSONObject, mine: Boolean, close: () -> Unit, reply: (String) -> Unit,
	edit: () -> Unit, delete: () -> Unit) {
	val c = MaterialTheme.colorScheme
	val context = LocalContext.current
	var picker by remember { mutableStateOf(false) }
	var confirm by remember { mutableStateOf(false) }
	val body = message.str("body").substringBeforeLast("![GIF](").trim()
	ModalBottomSheet(onDismissRequest = close, containerColor = c.surface) {
		Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp)) {
			Text("Reply with emoji", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
			Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
				for (symbol in listOf("❤️", "👍", "😂", "🔥", "😭")) {
					FilledTonalIconButton({ reply(symbol) }) { Text(symbol, style = MaterialTheme.typography.titleLarge) }
				}
				IconButton({ picker = true }) { Icon(painterResource(R.drawable.ic_emoji_mood), "More emoji") }
			}
			Column(Modifier.fillMaxWidth().background(c.onSurface.copy(alpha = .065f), RoundedCornerShape(22.dp))) {
				DropdownMenuItem(text = { Text("Reply") }, leadingIcon = { Icon(painterResource(R.drawable.ic_novel_comments), null) }, onClick = { reply("") })
				if (body.isNotBlank()) DropdownMenuItem(text = { Text("Copy text") }, leadingIcon = { Icon(painterResource(R.drawable.ic_content_copy), null) },
					onClick = {
						context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("Message",body))
						close()
					})
				if (mine) {
					DropdownMenuItem(text = { Text("Edit message") }, onClick = edit)
					DropdownMenuItem(text = { Text("Delete message",color=c.error) }, leadingIcon = { Icon(painterResource(R.drawable.ic_delete), null,tint=c.error) },
						onClick = { confirm = true })
				}
			}
		}
	}
	if (picker) EmojiPicker({picker=false},reply)
	if (confirm) AlertDialog(onDismissRequest = {confirm=false}, title = {Text("Delete message?")},
		text = { Text("This removes the message for both of you. Replies will stay in the conversation.") },
		confirmButton = {TextButton(delete) {Text("Delete",color=c.error)}},
		dismissButton = {TextButton({confirm=false}) {Text("Cancel")}})
}
