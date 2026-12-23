package org.koitharu.kotatsu.settings.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.res.painterResource
import org.koitharu.kotatsu.R
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.core.util.ext.HapticEffect
import org.koitharu.kotatsu.core.util.ext.rememberHapticEffect

/**
 * Material 3 single-choice picker dialog (replaces ListPreference's built-in dialog).
 */
@Composable
fun ChoiceDialog(
	title: String,
	entries: List<String>,
	selectedIndex: Int,
	onSelect: (Int) -> Unit,
	onDismiss: () -> Unit,
) {
	val haptic = rememberHapticEffect()
	val select: (Int) -> Unit = { index ->
		haptic(HapticEffect.CONFIRM)
		onSelect(index)
		onDismiss()
	}
	ChoiceSheet(title,entries,setOf(selectedIndex),onDismiss,select)

}

/**
 * Material 3 multi-choice picker dialog (replaces MultiSelectListPreference's dialog).
 */
@Composable
fun MultiChoiceDialog(
	title: String,
	entries: List<String>,
	selectedIndices: Set<Int>,
	onConfirm: (Set<Int>) -> Unit,
	onDismiss: () -> Unit,
) {
	var current by remember { mutableStateOf(selectedIndices) }
	val haptic = rememberHapticEffect()
	val toggle: (Int, Boolean) -> Unit = { index, checked ->
		haptic(if (checked) HapticEffect.TOGGLE_OFF else HapticEffect.TOGGLE_ON)
		current = if (checked) current - index else current + index
	}
	ChoiceSheet(title,entries,current,onDismiss,{ toggle(it,it in current) }) {
		haptic(HapticEffect.CONFIRM)
		onConfirm(current)
		onDismiss()
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceSheet(
	title:String, entries:List<String>, selected:Set<Int>, dismiss:()->Unit,
	pick:(Int)->Unit, applySelection:(()->Unit)?=null,
) {
	val c=MaterialTheme.colorScheme
	val angular=org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularSettings
	val shape=RoundedCornerShape(if(angular) 2.dp else 20.dp)
	var query by remember { mutableStateOf("") }
	val matches=remember(entries,query) { entries.indices.filter { entries[it].contains(query.trim(),ignoreCase=true) } }
	val initial=remember { selected.filter { it in entries.indices }.minOrNull() ?: 0 }
	ModalBottomSheet(
		onDismissRequest=dismiss,
		sheetState=rememberBottomSheetState(SheetValue.Hidden,setOf(SheetValue.Hidden,SheetValue.Expanded)),
		shape=RoundedCornerShape(topStart=if(angular) 0.dp else 28.dp,topEnd=if(angular) 0.dp else 28.dp),
		containerColor=c.surface,
	) {
		Column(Modifier.fillMaxWidth().imePadding().padding(horizontal=16.dp).padding(bottom=12.dp),
			verticalArrangement=Arrangement.spacedBy(10.dp)) {
			Row(verticalAlignment=Alignment.CenterVertically) {
				Column(Modifier.weight(1f).padding(start=6.dp)) {
					Text(title,style=MaterialTheme.typography.titleLarge,color=c.onSurface)
					val summary=if(applySelection==null) entries.getOrNull(initial).takeIf { initial in selected } else "${selected.size} selected"
					if(summary!=null) Text(summary,style=MaterialTheme.typography.labelLarge,color=c.primary)
				}
				IconButton(onClick=dismiss) { Icon(painterResource(R.drawable.ic_ap_close),"Cancel") }
			}
			if(entries.size>10) OutlinedTextField(value=query,onValueChange={query=it},singleLine=true,
				modifier=Modifier.fillMaxWidth(),shape=shape,placeholder={Text("Search options")},
				trailingIcon={if(query.isNotEmpty()) IconButton(onClick={query=""}) { Icon(painterResource(R.drawable.ic_ap_close),"Clear search") }})
			androidx.compose.runtime.key(query) {
				val state=rememberLazyListState(if(query.isEmpty()) (initial-1).coerceAtLeast(0) else 0)
				LazyColumn(Modifier.fillMaxWidth().weight(1f,fill=false).heightIn(max=420.dp).clip(shape).background(settingsCardColor()),state=state) {
					if(matches.isEmpty()) item { Text("No matching options",Modifier.padding(20.dp),color=c.onSurfaceVariant) }
					items(matches.size) { position ->
						val index=matches[position]
						val active=index in selected
						val fill by androidx.compose.animation.animateColorAsState(if(active) c.primaryContainer else settingsCardColor())
						Row(Modifier.fillMaxWidth().background(fill).clickable { pick(index) }.heightIn(min=54.dp).padding(horizontal=18.dp,vertical=10.dp),
							verticalAlignment=Alignment.CenterVertically) {
							val ink=if(active) c.onPrimaryContainer else c.onSurface
							Text(entries[index],Modifier.weight(1f),style=MaterialTheme.typography.titleSmall,color=ink)
							if(active) Icon(painterResource(R.drawable.ic_ap_check),"Selected",Modifier.size(22.dp),tint=ink)
						}
					}
				}
			}
			if(applySelection!=null) Button(onClick=applySelection,modifier=Modifier.fillMaxWidth(),shape=shape) { Text("Apply") }
		}
	}

}

/**
 * Text input dialog (replaces EditTextPreference's dialog).
 */
@Composable
fun TextInputDialog(
	title: String,
	initialValue: String,
	hint: String? = null,
	onConfirm: (String) -> Unit,
	onDismiss: () -> Unit,
) {
	var value by remember { mutableStateOf(initialValue) }
	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(title) },
		text = {
			OutlinedTextField(
				value = value,
				onValueChange = { value = it },
				placeholder = if (hint != null) {
					{ Text(hint) }
				} else null,
				singleLine = true,
				modifier = Modifier.fillMaxWidth(),
			)
		},
		confirmButton = {
			TextButton(onClick = {
				onConfirm(value)
				onDismiss()
			}) { Text("OK") }
		},
		dismissButton = {
			TextButton(onClick = onDismiss) { Text("Cancel") }
		},
	)
}

/**
 * Generic info / confirm dialog with a single OK button. Useful for "are you sure"-style
 * prompts launched from a Preference's onClick.
 */
@Composable
fun ConfirmDialog(
	title: String,
	message: String,
	confirmLabel: String = "OK",
	dismissLabel: String? = "Cancel",
	onConfirm: () -> Unit,
	onDismiss: () -> Unit,
) {
	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(title) },
		text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
		confirmButton = {
			TextButton(onClick = {
				onConfirm()
				onDismiss()
			}) { Text(confirmLabel) }
		},
		dismissButton = if (dismissLabel != null) {
			{ TextButton(onClick = onDismiss) { Text(dismissLabel) } }
		} else null,
	)
}
