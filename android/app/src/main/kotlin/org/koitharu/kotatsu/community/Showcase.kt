package org.koitharu.kotatsu.community

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.text.style.TextOverflow
import coil3.request.ImageRequest
import org.koitharu.kotatsu.core.util.ext.mangaExtra
import org.koitharu.kotatsu.core.util.ext.stableMangaCoverKey
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.main.ui.nav.rememberAnyDrawablePainter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.core.model.isInMode
import org.koitharu.kotatsu.core.model.isNsfw
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.home.ui.model.HomeMode
import org.koitharu.kotatsu.home.ui.model.StreamingKind

@Composable
internal fun FeaturedTitles(titles:List<JSONObject>) {
	if(titles.isEmpty()) { Text("No titles shared yet.");return }
	LazyRow(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
		items(titles){ title ->
			Column(Modifier.width(104.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
				AsyncImage(title.str("cover"),title.str("title"),Modifier.fillMaxWidth().aspectRatio(.7f)
					.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer),contentScale=ContentScale.Crop)
				Text(title.str("title"),maxLines=2,style=MaterialTheme.typography.titleSmall)
				Text(title.str("mode"),style=MaterialTheme.typography.labelSmall)
			}
		}
	}
}

// Both callers already scroll vertically. The curated shelf is capped at 24 titles.
@Composable
internal fun ProfileLibrary(titles: List<JSONObject>) {
	if (titles.isEmpty()) {
		Text("No titles shared yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
		return
	}
	BoxWithConstraints(Modifier.fillMaxWidth()) {
		val columns = when {
			maxWidth < 260.dp -> 2
			maxWidth < 460.dp -> 3
			else -> (maxWidth / 114.dp).toInt().coerceIn(4, 7)
		}
		Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
			titles.chunked(columns).forEach { row ->
				Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
					row.forEach { title ->
						Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
							AsyncImage(title.str("cover"), null, Modifier.fillMaxWidth().aspectRatio(.7f)
								.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer),
								contentScale = ContentScale.Crop)
							Text(title.str("title"), minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
								style = MaterialTheme.typography.labelLarge)
							Text(title.str("mode"), style = MaterialTheme.typography.labelSmall,
								color = MaterialTheme.colorScheme.onSurfaceVariant)
						}
					}
					repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
				}
			}
		}
	}
}

@Composable
internal fun ShowcaseEditor(profile:JSONObject,settings:AppSettings,favourites:FavouritesRepository,close:()->Unit) {
	val context=LocalContext.current
	val scope=rememberCoroutineScope()
	val options=remember { JSONObject(profile.getJSONObject("options").toString()) }
	val featured=remember { options.rows("favorites").toMutableStateList() }
	val shelf=remember { options.rows("shelf").toMutableStateList() }
	var pinned by remember { mutableLongStateOf(options.optLong("pinned")) }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf("") }
	var query by remember { mutableStateOf("") }
	var mode by remember { mutableStateOf("All") }
	var destination by remember { mutableStateOf("") }
	val selected=if(destination=="Featured") featured else shelf
	fun run(action:suspend ()->Unit) {
		if(busy)return
		busy=true;error=""
		scope.launch {
			try { action() } catch(e:CancellationException){throw e}
			catch(e:Exception){error=e.message.orEmpty()}
			finally { busy=false }
		}
	}
	val titles by produceState(emptyList<Pair<JSONObject, ImageRequest>>()) {
		if(!settings.inPrivateSpace) value=withContext(Dispatchers.IO) {
			favourites.getAllManga().filterNot { it.isNsfw() || org.koitharu.kotatsu.core.model.MangaSource(it.source.name).isNsfw() }.map {
				val type=when {
					it.source.isInMode(HomeMode.NOVEL,StreamingKind.ANIME) -> "Novel"
					it.source.isInMode(HomeMode.ANIME,StreamingKind.TV_MOVIES) -> "TV & Movies"
					it.source.isInMode(HomeMode.ANIME,StreamingKind.ANIME) -> "Anime"
					else -> "Manga"
				}
				val cover=it.coverUrl.orEmpty().substringBefore('?').substringBefore('#')
				val request = ImageRequest.Builder(context).data(it.coverUrl).apply { mangaExtra(it); stableMangaCoverKey(it, it.coverUrl) }.build()
				JSONObject().put("title",it.title).put("mode",type).put("cover",cover.takeIf { url -> url.startsWith("https://") && '@' !in url }.orEmpty()) to request
			}
		}
	}
	val c = MaterialTheme.colorScheme
	val type = MaterialTheme.typography
	val shape = RoundedCornerShape(20.dp)
	if (destination.isNotEmpty()) {
		val draft = remember(destination) { selected.toMutableStateList() }
		val limit = if (destination=="Featured") 3 else 24
		fun cancel() { destination=""; query=""; mode="All" }
		BackHandler { cancel() }
		val results = remember(mode,query,titles) {
			titles.filter { (t,_) -> (mode=="All" || t.str("mode")==mode) && t.str("title").contains(query.trim(),true) }
		}
		Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
			ProfileBar(destination,::cancel) {
				Text("${draft.size} / $limit",color=c.primary,style=type.labelLarge)
				TextButton({selected.clear();selected.addAll(draft);cancel()}) { Text("Done") }
			}
			Column(Modifier.padding(horizontal=16.dp)) {
				TextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,shape=CircleShape,
					placeholder={Text("Search favourites")},leadingIcon={Icon(rememberAnyDrawablePainter(R.drawable.ic_search),null)},
					trailingIcon={if(query.isNotBlank())ProfileIcon(R.drawable.ic_close,"Clear"){query=""}},
					colors=TextFieldDefaults.colors(unfocusedIndicatorColor=androidx.compose.ui.graphics.Color.Transparent,
						focusedIndicatorColor=androidx.compose.ui.graphics.Color.Transparent))
				ProfileSections(listOf("All","Manga","Novel","Anime","TV"),if(mode=="TV & Movies")"TV" else mode,c.primary) {
					mode=if(it=="TV") "TV & Movies" else it
				}
				if(draft.isNotEmpty()) LazyRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
					items(draft) { t ->
						InputChip(selected=true,onClick={draft.remove(t)},label={Text(t.str("title"),Modifier.widthIn(max=124.dp),maxLines=1,overflow=TextOverflow.Ellipsis)},
							trailingIcon={Icon(rememberAnyDrawablePainter(R.drawable.ic_close), "Remove",Modifier.size(16.dp))})
					}
				}
				if(results.isEmpty()) Text(if(settings.inPrivateSpace)"Favourites are hidden in Private Space." else "No matching favourites.",Modifier.padding(vertical=20.dp))
				key(mode,query) {
					LazyVerticalGrid(GridCells.Adaptive(96.dp),contentPadding=PaddingValues(vertical=12.dp),
						horizontalArrangement=Arrangement.spacedBy(10.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
						items(results) { (title,request) ->
							val match=draft.find { it.str("title")==title.str("title") && it.str("mode")==title.str("mode") }
							val active=match!=null
							val tile=RoundedCornerShape(14.dp)
							Column(Modifier.clip(tile).clickable(enabled=active || draft.size<limit) {
								if(match!=null) draft.remove(match) else draft.add(title)
							}) {
								Box(Modifier.fillMaxWidth().aspectRatio(.7f).clip(tile).background(c.surfaceContainerHigh)
									.then(if(active)Modifier.border(3.dp,c.primary,tile) else Modifier)) {
									Icon(rememberAnyDrawablePainter(R.drawable.ic_images),null,Modifier.align(Alignment.Center),tint=c.onSurfaceVariant)
									AsyncImage(request,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
									Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(23.dp).background(
										if(active)c.primary else c.scrim.copy(alpha=.55f),CircleShape),contentAlignment=Alignment.Center) {
										Icon(rememberAnyDrawablePainter(if(active) R.drawable.ic_check else R.drawable.ic_add),
											if(active)"Remove" else "Select",Modifier.size(16.dp),tint=if(active)c.onPrimary else androidx.compose.ui.graphics.Color.White)
									}
								}
								Text(title.str("title"),Modifier.padding(top=6.dp),maxLines=2,overflow=TextOverflow.Ellipsis,style=type.labelLarge)
								Text(title.str("mode"),style=type.labelSmall,color=c.onSurfaceVariant)
							}
						}
					}
				}
			}
		}
		return
	}
	Column(Modifier.fillMaxSize().navigationBarsPadding()) {
		ProfileBar("Showcase",close) {
			Button({run {
				options.put("pinned",pinned)
					.put("favorites",JSONArray(featured)).put("shelf",JSONArray(shelf))
				context.communityRequest("forum/profile/showcase","PUT",options)
				close()
			}},enabled=!busy,modifier=Modifier.padding(end=10.dp)){Text("Save")}
		}
		if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
		if(error.isNotEmpty())Text(error,color=c.error)
		LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
			item {
				Text("On your profile",style=type.titleMedium)
				Text("Only selected titles, covers and media types are shared.",style=type.bodySmall,color=c.onSurfaceVariant)
			}
			items(listOf("Featured","Library")) { label ->
				val entries=if(label=="Featured")featured else shelf
				val max=if(label=="Featured")3 else 24
				Column(Modifier.fillMaxWidth().clip(shape).background(c.surfaceContainerLow)
					.clickable(enabled=!busy){destination=label}.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
					Row(verticalAlignment=Alignment.CenterVertically) {
						Text(if(label=="Featured")"Featured favourites" else "Curated library",Modifier.weight(1f),style=type.titleSmall)
						Text("${entries.size} / $max",style=type.labelLarge,color=c.onSurfaceVariant)
						Icon(rememberAnyDrawablePainter(R.drawable.ic_chevron_right),null,Modifier.size(20.dp))
					}
					if(entries.isNotEmpty()) {
						if (label == "Library") ProfileLibrary(entries) else FeaturedTitles(entries)
					}
					else Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
						repeat(3) {
							Box(Modifier.weight(1f).height(88.dp).clip(RoundedCornerShape(12.dp)).background(c.surfaceContainerHigh),
								contentAlignment=Alignment.Center) {
								Icon(rememberAnyDrawablePainter(R.drawable.ic_add),null,tint=c.onSurfaceVariant)
							}
						}
					}
				}
			}
			if(profile.rows("quotes").isNotEmpty()) item {
				Text("Pinned quote",style=type.titleMedium)
				profile.rows("quotes").forEach { quote ->
					val id=quote.optLong("id")
					Row(Modifier.fillMaxWidth().clickable { pinned=if(pinned==id)0 else id },verticalAlignment=Alignment.CenterVertically) {
						Checkbox(pinned==id,null)
						Text(quote.str("quoted_text"),Modifier.padding(12.dp),maxLines=2,overflow=TextOverflow.Ellipsis)
					}
				}
			}
			item {
				Text("Privacy & messages",style=type.titleMedium)
				Spacer(Modifier.height(10.dp))
				Column(Modifier.clip(shape).background(c.surfaceContainerLow).padding(horizontal=16.dp)) {
					listOf("comments" to "Show discussion comments","stats" to "Show stats","library" to "Show curated library","messages" to "Allow messages").forEachIndexed { i,(field,label) ->
						var checked by remember { mutableStateOf(options.optBoolean(field,field=="messages")) }
						if(i>0) HorizontalDivider(color=c.outlineVariant.copy(alpha=.35f))
						Row(Modifier.heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically) {
							Text(label,Modifier.weight(1f),style=type.bodyMedium)
							Switch(checked,{checked=it;options.put(field,it)})
						}
					}
				}
			}
		}
	}
}
