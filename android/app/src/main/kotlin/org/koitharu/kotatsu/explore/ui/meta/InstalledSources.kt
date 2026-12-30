package org.koitharu.kotatsu.explore.ui.meta

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularLibrary
import org.koitharu.kotatsu.core.ui.image.FaviconView

@Composable
internal fun InstalledSources(sources: List<ExploreSourceEntry>, actions: ExploreHeaderActions, dismiss: () -> Unit) {
	val grid by actions.sourceGrid.collectAsState()
	val columns by actions.sourceColumns.collectAsState()
	val colors = MaterialTheme.colorScheme
	var query by remember { mutableStateOf("") }
	val visible = remember(sources, query) {
		val term = query.trim()
		sources.filter { it.title.contains(term, true) || it.summary.contains(term, true) }
	}
	val shape = RoundedCornerShape(if (angularLibrary) 0.dp else 18.dp)
	Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
		TextButton({ dismiss(); actions.onManageExtensions() }, Modifier.weight(1f), contentPadding = PaddingValues(6.dp)) {
			Text(stringResource(R.string.manage_extensions), fontWeight = FontWeight.Bold)
		}
		IconButton(actions.onLanguageFilter) {
			Icon(painterResource(R.drawable.ic_language_filter), stringResource(R.string.filter_by_language))
		}
		IconButton({ actions.onSourceGrid(!grid) }) {
			Icon(painterResource(if (grid) R.drawable.ic_list else R.drawable.ic_grid),
				stringResource(if (grid) R.string.list else R.string.grid))
		}
		IconButton({ dismiss(); actions.onOpenExtensionSettings() }) {
			Icon(painterResource(R.drawable.ic_extension_settings), stringResource(R.string.extension_settings))
		}
	}
	TextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
		placeholder = { Text("Search sources or languages") }, shape = shape,
		leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
		trailingIcon = {
			if (query.isNotEmpty()) IconButton({ query = "" }) {
				Icon(painterResource(R.drawable.ic_close), "Clear search")
			}
		},
		colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent,
			unfocusedIndicatorColor = Color.Transparent, focusedContainerColor = colors.surfaceContainerHigh,
			unfocusedContainerColor = colors.surfaceContainerHigh))
	val state = rememberLazyGridState()
	LaunchedEffect(query, grid) { state.scrollToItem(0) }
	LazyVerticalGrid(
		columns = GridCells.Fixed(if (grid) columns.coerceIn(2, (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / 120).coerceIn(2, 5)) else 1), state = state,
		modifier = Modifier.fillMaxWidth().imePadding(), contentPadding = PaddingValues(bottom = 20.dp),
		horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
	) {
		if (visible.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
			Text(if (sources.isEmpty()) "No sources visible. Check languages or manage extensions." else "No matching sources",
				Modifier.padding(16.dp), color = colors.onSurfaceVariant)
		}
		items(visible, key = { it.source.name }) { entry ->
			var more by remember { mutableStateOf(false) }
			fun launch(action: (ExploreSourceEntry) -> Unit) { more = false; dismiss(); action(entry) }
			val tile = Modifier.fillMaxWidth().clip(shape).background(colors.onSurface.copy(alpha = .055f))
				.combinedClickable(onClick = { launch(actions.onOpenSource) }, onLongClick = { more = true })
			Box {
				if (grid) {
					Column(tile.padding(vertical = 14.dp, horizontal = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
						SourceLogo(entry)
						Text(entry.title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge,
							maxLines = 1, overflow = TextOverflow.Ellipsis)
					}
					IconButton({ more = true }, Modifier.align(Alignment.TopEnd).size(36.dp)) {
						Icon(painterResource(R.drawable.ic_more_vert), "Options for ${entry.title}", Modifier.size(18.dp), tint = colors.onSurfaceVariant)
					}
				} else {
					Row(tile.padding(start = 12.dp, end = 4.dp).heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically) {
						SourceLogo(entry)
						Column(Modifier.weight(1f).padding(8.dp)) {
							Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
							if (entry.summary.isNotBlank()) Text(entry.summary, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
						}
						if (entry.hasWebsite) IconButton({ launch(actions.onSourceWeb) }) {
							Icon(painterResource(R.drawable.ic_website), stringResource(R.string.open_website), Modifier.size(21.dp))
						}
						IconButton({ launch(actions.onSourceSettings) }) {
							Icon(painterResource(R.drawable.ic_extension_settings), stringResource(R.string.extension_settings), Modifier.size(21.dp))
						}
					}
				}
				DropdownMenu(more, { more = false }, shape = shape, containerColor = colors.surfaceContainerHigh) {
					if (entry.hasWebsite) DropdownMenuItem(text = { Text(stringResource(R.string.open_website)) },
						onClick = { launch(actions.onSourceWeb) })
					DropdownMenuItem(text = { Text(stringResource(R.string.extension_settings)) },
						onClick = { launch(actions.onSourceSettings) })
					DropdownMenuItem(text = { Text(stringResource(if (entry.source.isPinned) R.string.unpin else R.string.pin)) },
						onClick = { more = false; actions.onPin(entry) })
					DropdownMenuItem(text = { Text("Add shortcut") }, onClick = { launch(actions.onShortcut) })
					DropdownMenuItem(text = { Text(stringResource(R.string.hide)) }, onClick = { more = false; actions.onHide(entry) })
				}
			}
		}
	}
}

@Composable
private fun SourceLogo(entry: ExploreSourceEntry) {
	Box {
		AndroidView(factory = { FaviconView(it) }, modifier = Modifier.size(40.dp).padding(3.dp),
			update = { icon ->
				if (icon.tag != entry.source.name) {
					icon.tag = entry.source.name
					icon.setImageAsync(entry.source)
				}
			})
		if (entry.source.isPinned) Icon(painterResource(R.drawable.ic_pin_small), "Pinned",
			Modifier.align(Alignment.BottomStart).size(14.dp), tint = MaterialTheme.colorScheme.primary)
		if (entry.hasUpdate) Badge(Modifier.align(Alignment.TopEnd))
	}
}
