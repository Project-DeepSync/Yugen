package org.koitharu.kotatsu.settings.sources.catalog.stores

import androidx.compose.foundation.layout.*
import org.koitharu.kotatsu.settings.sources.catalog.kind
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.settings.compose.QuickChoices
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionKind
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionStoreState

@Composable
internal fun StoreFilters(stores: List<ExtensionStoreState>, submit: (List<ExtensionStoreState>, Boolean) -> Unit) {
	var selected by rememberSaveable { mutableIntStateOf(0) }
	var text by rememberSaveable { mutableStateOf("") }
	val rows = remember(stores, selected, text) {
		val kind = listOf(null, ExtensionKind.MANGA, ExtensionKind.ANIME, ExtensionKind.NOVEL)[selected]
		val term = text.trim()
		stores.filter { row ->
			val match = row.store.displayName.contains(term, true) || row.store.indexUrl.contains(term, true)
			if (kind == null && match) true else row.catalog.any {
				(kind == null || it.kind == kind) && (match || it.name.contains(term, true))
			}
		}
	}
	LaunchedEffect(rows, selected, text) { submit(rows, selected != 0 || text.isNotBlank()) }
	Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
		QuickChoices(listOf("All", "Manga", "Anime", "Novels"), selected) { selected = it }
		TextField(text, { text = it }, Modifier.fillMaxWidth(), singleLine = true,
			shape = RoundedCornerShape(28.dp), placeholder = { Text("Search stores or extensions") },
			leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
			trailingIcon = { if (text.isNotEmpty()) IconButton({ text = "" }) { Icon(painterResource(R.drawable.ic_close), "Clear") } },
			colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
		Text(if (rows.isEmpty()) "No matching stores" else "${rows.size} stores · ${rows.sumOf { it.catalog.size }} extensions",
			Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
	}
}
