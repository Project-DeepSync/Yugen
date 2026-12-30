package org.koitharu.kotatsu.community

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONObject

private val mentionStart = Regex("""(?:^|\s)@([\p{L}\p{N}_.-]{0,40})$""")
private val unsafeHandle = Regex("""[^\p{L}\p{N}_.-]""")

@Composable
internal fun MentionField(
	value: String, onValueChange: (String) -> Unit, modifier: Modifier,
	enabled: Boolean = true, outlined: Boolean = false, maxLength: Int = Int.MAX_VALUE,
	shape: Shape = MaterialTheme.shapes.extraLarge, minLines: Int = 1, maxLines: Int = 5,
	textStyle: TextStyle = LocalTextStyle.current, colors: TextFieldColors = TextFieldDefaults.colors(),
	label: (@Composable () -> Unit)? = null, placeholder: (@Composable () -> Unit)? = null,
) {
	val context = LocalContext.current
	var state by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
	val field = if (state.text == value) state else TextFieldValue(value, TextRange(value.length))
	SideEffect { if (state.text != value) state = field }
	var focused by remember { mutableStateOf(false) }
	var dismissed by remember { mutableStateOf(false) }
	val cursor = field.selection.start
	val query = if (enabled && focused && !dismissed && field.selection.collapsed)
		mentionStart.find(value.take(cursor))?.groupValues?.get(1) else null
	var matches by remember(query) { mutableStateOf(emptyList<JSONObject>()) }
	LaunchedEffect(query) {
		if (query == null) return@LaunchedEffect
		delay(180)
		try {
			val session = CommunityPrefs.loadSession(context) ?: return@LaunchedEffect
			matches = context.communityRequest("forum/mentions?q="+Uri.encode(query)).rows()
		} catch (e: CancellationException) { throw e }
		catch (_: Exception) { matches = emptyList() }
	}
	fun update(next: TextFieldValue) {
		if (next.text.length > maxLength) return
		dismissed = false
		state = next
		if (next.text != value) onValueChange(next.text)
	}
	Box(modifier) {
		val input = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
		if (outlined) OutlinedTextField(field, ::update, input, enabled=enabled, shape=shape,
			minLines=minLines, maxLines=maxLines, label=label, placeholder=placeholder)
		else TextField(field, ::update, input, enabled=enabled, shape=shape, colors=colors,
			minLines=minLines, maxLines=maxLines, label=label, placeholder=placeholder, textStyle=textStyle)
		if (query != null && matches.isNotEmpty()) DropdownMenu(
			expanded=true, onDismissRequest={dismissed=true}, modifier=Modifier.heightIn(max=216.dp),
			properties=PopupProperties(focusable=false),
		) {
			matches.forEach { person ->
				val name=person.str("pseudo")
				val username = person.str("username")
				val handle = if (username.isNotBlank()) "@$username " else "@"+name.replace(unsafeHandle,"_")+"#"+person.optLong("id")+" "
				val start=cursor-query.length-1
				DropdownMenuItem(text={Text(if (username.isBlank()) name else "$name · @$username")},leadingIcon={AvatarBadge(name,person.str("avatar_url"),32)},
					enabled=value.length-query.length-1+handle.length<=maxLength,
					onClick={ update(TextFieldValue(value.replaceRange(start,cursor,handle),TextRange(start+handle.length))) })
			}
		}
	}
}
