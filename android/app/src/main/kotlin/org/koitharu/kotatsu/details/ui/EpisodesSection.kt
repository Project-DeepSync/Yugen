package org.koitharu.kotatsu.details.ui

import android.view.View
import android.widget.ImageButton
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.ImageLoader
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.anime.AnimeEpisodeFilters
import org.koitharu.kotatsu.anime.player.*
import org.koitharu.kotatsu.core.model.LocalMangaSource
import org.koitharu.kotatsu.core.prefs.ChaptersSortOrder
import org.koitharu.kotatsu.core.ui.menu.MenuPopup
import org.koitharu.kotatsu.core.util.AlphanumComparator
import org.koitharu.kotatsu.details.data.MangaDetails
import org.koitharu.kotatsu.details.ui.model.HistoryInfo
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter

private enum class EpisodeTab(val icon: Int, val label: String) {
	LIST(R.drawable.ic_list, "List"), PREVIEWS(R.drawable.ic_ap_grid, "Previews"), BOOKMARKS(R.drawable.ic_bookmark, "Bookmarks"),
}

@Composable
internal fun EpisodesSection(
	details: MangaDetails,
	manga: Manga,
	historyInfo: HistoryInfo,
	imageLoader: ImageLoader,
	actions: DetailsExpressiveActions,
	bookmarks: Set<Long>,
	onEpisodeClick: (MangaChapter) -> Unit,
) {
	val context = LocalContext.current
	val colors = MaterialTheme.colorScheme
	val all = details.allChapters
	val current = historyInfo.history?.chapterId
	val historyIndex = remember(all, current) { all.indexOfFirst { it.id == current } }
	var tab by rememberSaveable { mutableStateOf(EpisodeTab.PREVIEWS) }
	var preset by remember { mutableStateOf(AnimePlaybackSession.audioPreset(context)) }
	var allAudio by rememberSaveable { mutableStateOf(false) }
	var picked by rememberSaveable { mutableStateOf<Int?>(null) }
	var query by rememberSaveable { mutableStateOf("") }
	var searching by rememberSaveable { mutableStateOf(false) }
	var sort by rememberSaveable { mutableStateOf(ChaptersSortOrder.SOURCE) }
	var reverse by rememberSaveable { mutableStateOf(false) }
	var downloads by rememberSaveable { mutableStateOf(false) }
	var grid by rememberSaveable { mutableStateOf(false) }
	val seasons = remember(all) { all.map(AnimeEpisodeFilters::seasonOf) }
	val audio = remember(all, preset, allAudio) {
		if (allAudio) all.indices.toList()
		else AnimeEpisodeFilters.visibleIndices(all.map(AnimeEpisodeFilters::audioOf), preset, -1)
	}
	val keys = remember(audio, seasons) { AnimeEpisodeFilters.seasonKeys(audio.map { seasons[it] }) }
	fun seasonAt(i: Int) = AnimeEpisodeFilters.keyOf(seasons.getOrNull(i))
	val season = picked?.takeIf { it in keys } ?: seasonAt(historyIndex).takeIf { historyIndex >= 0 && it in keys } ?: keys.firstOrNull()
	val shown = remember(all, audio, season, tab, bookmarks, query, sort, reverse, downloads) {
		val filtered = audio.filter { i ->
			val ep = all[i]
			(season == null || seasonAt(i) == season) &&
				(tab != EpisodeTab.BOOKMARKS || ep.id in bookmarks) &&
				(!downloads || ep.source == LocalMangaSource) &&
				(query.isBlank() || ep.title.orEmpty().contains(query.trim(), true) ||
					AnimePlaybackSession.episodeLabel(ep).contains(query.trim(), true))
		}
		val ordered = when (sort) {
			ChaptersSortOrder.SOURCE -> filtered
			ChaptersSortOrder.DATE -> filtered.sortedBy { all[it].uploadDate.takeIf { d -> d > 0 } ?: Long.MAX_VALUE }
			ChaptersSortOrder.NAME -> filtered.sortedWith(compareBy(AlphanumComparator()) { i: Int ->
				all[i].title ?: AnimePlaybackSession.episodeLabel(all[i])
			})
		}
		if (reverse) ordered.asReversed() else ordered
	}
	val state = rememberLazyGridState()
	LaunchedEffect(shown, tab, grid) { state.scrollToItem(0) }
	var selected by remember(shown, all) { mutableStateOf(emptySet<Int>()) }
	val selecting = selected.isNotEmpty()
	fun toggle(i: Int) { selected = if (i in selected) selected - i else selected + i }
	var remove by remember { mutableStateOf(emptySet<Long>()) }
	if (remove.isNotEmpty()) {
		AlertDialog(
			onDismissRequest = { remove = emptySet() },
			title = { Text("Remove downloaded episodes?") },
			text = { Text("Delete ${remove.size} selected downloads from this device?") },
			confirmButton = { TextButton(onClick = {
				actions.onEpisodeRemove(remove)
				remove = emptySet()
				selected = emptySet()
			}) { Text(stringResource(R.string.delete)) } },
			dismissButton = { TextButton(onClick = { remove = emptySet() }) { Text(stringResource(android.R.string.cancel)) } },
		)
	}
	BackHandler(selecting || searching) {
		if (selecting) selected = emptySet() else { searching = false; query = "" }
	}

	Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
		Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
			if (selecting) {
				IconButton({ selected = emptySet() }) { Icon(painterResource(R.drawable.ic_close), "Cancel selection") }
				Text("${selected.size} selected", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
				val ids = selected.mapTo(linkedSetOf()) { all[it].id }
				val single = ids.singleOrNull()
				if (single != null) {
					IconButton({ actions.onEpisodeBookmark(single, single !in bookmarks); selected = emptySet() }) {
						Icon(painterResource(if (single in bookmarks) R.drawable.ic_bookmark_checked else R.drawable.ic_bookmark),
							if (single in bookmarks) "Remove bookmark" else "Bookmark episode")
					}
				}
				EpisodeMenu { anchor ->
					val range = shown.dropWhile { it !in selected }.dropLastWhile { it !in selected }
					MenuPopup(anchor).apply {
						inflate(R.menu.mode_chapters)
						setForceShowIcon(true)
						menu.findItem(R.id.action_save).isVisible = selected.none { all[it].source == LocalMangaSource }
						menu.findItem(R.id.action_delete).isVisible = selected.all { all[it].source == LocalMangaSource }
						menu.findItem(R.id.action_mark_current).isVisible = single != null
						menu.findItem(R.id.action_browser).isVisible = single != null && details.sourceManga.source != LocalMangaSource
						menu.findItem(R.id.action_select_range).isVisible = range.size > ids.size
						menu.findItem(R.id.action_select_all).isVisible = ids.size < shown.size
						setOnMenuItemClickListener {
							when (it.itemId) {
								R.id.action_select_range -> selected = range.toSet()
								R.id.action_select_all -> selected = shown.toSet()
								R.id.action_delete -> remove = ids
								else -> {
									when (it.itemId) {
										R.id.action_save -> actions.onEpisodeDownload(ids)
										R.id.action_mark_current -> single?.let(actions.onEpisodeCurrent)
										R.id.action_browser -> single?.let(actions.onEpisodeBrowser)
									}
									selected = emptySet()
								}
							}
							true
						}
						show()
					}
				}
			} else {
				if (searching) {
					TextField(query, { query = it }, Modifier.weight(1f), singleLine = true,
						placeholder = { Text("Search episodes") })
				} else {
					EpisodeTab.entries.forEach { option ->
						FilledIconToggleButton(tab == option, { tab = option }, shape = RoundedCornerShape(14.dp)) {
							Icon(painterResource(option.icon), option.label, Modifier.size(21.dp))
						}
					}
					Spacer(Modifier.weight(1f))
				}
				IconButton({ searching = !searching; query = "" }) {
					Icon(painterResource(if (searching) R.drawable.ic_close else R.drawable.ic_search), if (searching) "Close search" else "Search")
				}
				EpisodeMenu { anchor ->
					MenuPopup(anchor).apply {
						inflate(R.menu.opt_chapters)
						setForceShowIcon(true)
						menu.removeItem(R.id.action_search)
						menu.removeItem(R.id.action_merge_scanlators)
						val checkedSort = when (sort) {
							ChaptersSortOrder.SOURCE -> R.id.action_sort_source
							ChaptersSortOrder.NAME -> R.id.action_sort_by_name
							ChaptersSortOrder.DATE -> R.id.action_sort_by_date
						}
						menu.findItem(checkedSort).isChecked = true
						menu.findItem(R.id.action_reversed).isChecked = reverse
						menu.findItem(R.id.action_downloaded).isChecked = downloads
						menu.findItem(R.id.action_grid_view).isChecked = grid
						setOnMenuItemClickListener {
							when (it.itemId) {
								R.id.action_sort_source -> sort = ChaptersSortOrder.SOURCE
								R.id.action_sort_by_name -> sort = ChaptersSortOrder.NAME
								R.id.action_sort_by_date -> sort = ChaptersSortOrder.DATE
								R.id.action_reversed -> reverse = !reverse
								R.id.action_downloaded -> downloads = !downloads
								R.id.action_grid_view -> grid = !grid
							}
							true
						}
						show()
					}
				}
			}
		}
		if (!selecting) {
			if (season != null) SeasonPicker(keys, season, { key -> audio.count { seasonAt(it) == key } }) { picked = it }
			EpisodesHeader(shown.size, false, reverse.not(), preset, { reverse = !reverse }) {
				preset = it
				allAudio = false
				AnimePlaybackSession.setAudioPreset(context, it)
			}
			if (audio.size < all.size || allAudio) AudioFilterHint(all.size - audio.size, preset == "dub", allAudio) { allAudio = !allAudio }
		}
		if (shown.isEmpty()) {
			Text(when {
				downloads -> "No downloaded episodes match these filters."
				tab == EpisodeTab.BOOKMARKS && bookmarks.isEmpty() -> "Hold an episode and tap the bookmark icon to save it here."
				else -> "No matching episodes."
			}, Modifier.padding(vertical = 24.dp), color = colors.onSurfaceVariant)
		}
		LazyVerticalGrid(
			columns = if (grid) GridCells.Adaptive(108.dp) else GridCells.Fixed(1),
			state = state, modifier = Modifier.weight(1f, fill = false),
			contentPadding = PaddingValues(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			items(shown, key = { all[it].id }) { i ->
				val episode = all[i]
				val click = { if (selecting) toggle(i) else onEpisodeClick(episode) }
				val hold = { toggle(i) }
				val watched = i < historyIndex || (i == historyIndex && historyInfo.percent >= .9f)
				if (!grid && tab == EpisodeTab.PREVIEWS) {
					EpisodeCard(episode, manga, imageLoader, episode.id == current, false, watched, season != null,
						onClick = click, onHold = hold, checked = if (selecting) i in selected else null,
						onDownload = if (selecting || episode.source == LocalMangaSource) null else {
							{ actions.onEpisodeDownload(setOf(episode.id)) }
						})
				} else {
					val active = if (selecting) i in selected else episode.id == current
					Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
						.background(if (active) colors.primaryContainer else if (grid) colors.surfaceContainer else colors.surface)
						.combinedClickable(onClick = click, onLongClick = hold).padding(12.dp),
						verticalAlignment = Alignment.CenterVertically) {
						Column(Modifier.weight(1f)) {
							val number = AnimePlaybackSession.episodeLabel(episode)
							val title = episode.title?.takeIf { it.isNotBlank() && !grid } ?: number
							Text(title, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
								color = if (active) colors.onPrimaryContainer else if (watched) colors.onSurfaceVariant else colors.onSurface,
								maxLines = 2, overflow = TextOverflow.Ellipsis)
							if (title != number && !title.startsWith(number)) Text(number, style = MaterialTheme.typography.bodySmall)
						}
						if (selecting) Checkbox(i in selected, null)
						else if (episode.id in bookmarks) Icon(painterResource(R.drawable.ic_bookmark_checked), "Bookmarked", Modifier.size(18.dp))
						else if (watched) Icon(painterResource(R.drawable.ic_ap_check), "Watched", Modifier.size(18.dp))
					}
				}
			}
		}
	}
}

@Composable
private fun EpisodeMenu(open: (View) -> Unit) {
	val colors = MaterialTheme.colorScheme
	AndroidView(
		modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(colors.surfaceContainerHigh),
		factory = { context -> ImageButton(context).apply {
			setImageResource(R.drawable.ic_more_vert)
			contentDescription = context.getString(R.string.more)
			background = null
			setPadding(0, 0, 0, 0)
		} },
		update = { button ->
			button.setColorFilter(colors.onSurface.toArgb())
			button.setOnClickListener { open(it) }
		},
	)
}
