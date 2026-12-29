package org.koitharu.kotatsu.community

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.*
import org.json.JSONObject
import org.koitharu.kotatsu.anime.player.AnimePlayerLauncher
import org.koitharu.kotatsu.core.model.isNsfw
import org.koitharu.kotatsu.core.nav.ReaderIntent
import org.koitharu.kotatsu.core.parser.MangaDataRepository
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.explore.data.MangaSourcesRepository
import org.koitharu.kotatsu.parsers.model.MangaListFilter
import org.koitharu.kotatsu.reader.ui.ReaderState

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ChapterDependencies {
	val sources: MangaSourcesRepository
	val repositories: MangaRepository.Factory
	val settings: AppSettings
	val data: MangaDataRepository
}

// Match the server's normalizeUrlPath. Never launch a URL supplied by a post.
private fun String.chapterKey() = replaceFirst(Regex("^https?://[^/]+", RegexOption.IGNORE_CASE), "")
	.substringBefore('#').trimEnd('/').ifEmpty { "/" }

@Composable
internal fun ChapterSourceTitle(title: String, ref: JSONObject) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	var busy by remember(ref) { mutableStateOf(false) }
	Text(if (busy) "$title …" else title, style = MaterialTheme.typography.titleMedium,
		color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
		textDecoration = TextDecoration.Underline,
		modifier = Modifier.clickable(enabled = !busy, onClickLabel = "Open in source") {
			busy = true
			scope.launch {
				try {
					val deps = EntryPointAccessors.fromApplication(context.applicationContext, ChapterDependencies::class.java)
					val (work, chapter) = withContext(Dispatchers.IO) {
						val source = deps.sources.getEnabledSources().singleOrNull {
							it.name.lowercase().take(80) == ref.str("source")
						} ?: error("Unavailable source")
						val key = ref.str("workKey")
						val name = ref.str("workTitle")
						require(key.isNotBlank() && name.isNotBlank())
						val repo = deps.repositories.create(source)
						val cached = deps.data.findSourceTitles(source.name, name)
							.singleOrNull { it.publicUrl.ifBlank { it.title }.chapterKey() == key }
						val seed = cached ?: repo.getList(0, null, MangaListFilter(query = name)).single {
							it.source.name == source.name && it.publicUrl.ifBlank { it.title }.chapterKey() == key
						}
						val details = repo.getDetails(seed)
						require(!deps.settings.isNsfwContentDisabled || !details.isNsfw())
						details to details.chapters.orEmpty().single { it.url.chapterKey() == ref.str("chapterKey") }
					}
					val incognito = deps.settings.isIncognitoModeEnabled(work.isNsfw())
					if (ref.str("mediaType") in listOf("ANIME", "MOVIES")) {
						AnimePlayerLauncher.openEpisode(context, work, chapter.id, incognito)
					} else {
						val intent = ReaderIntent.Builder(context).manga(work).branch(chapter.branch)
							.state(ReaderState(chapter.id, 0, 0))
						if (incognito) intent.incognito()
						context.startActivity(intent.build().intent)
					}
				} catch (e: CancellationException) {
					throw e
				} catch (_: Exception) {
					Toast.makeText(context, "Couldn’t find this entry. Check that the original source is enabled.", Toast.LENGTH_LONG).show()
				} finally { busy = false }
			}
		})
}
