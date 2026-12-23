package org.koitharu.kotatsu.anime

import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.scrobbling.anilist.data.AniListRepository
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService

private val seriesIds = android.util.LruCache<String, Long>(100)

internal suspend fun AniListRepository.mappedPreview(database: MangaDatabase, manga: Manga, number: Int): AniListRepository.EpisodePreview? {
    if (number <= 0) return null
    val links = database.getScrobblingDao().findAll(manga.id)
    for (service in listOf(ScrobblerService.ANILIST, ScrobblerService.MAL)) {
        val id = links.firstOrNull { it.scrobbler == service.id }?.targetId ?: exportedId(manga.id, service) ?: continue
        return episodePreview(id, service == ScrobblerService.MAL, number)
    }
    fun normalized(name: String) = name.lowercase().filter { it.isLetterOrDigit() }
    val title = normalized(manga.title)
    if (title.isBlank()) return null
    val id = seriesIds.get(title) ?: search(manga.title, novel = false, anime = true, limit = 5, hideAdult = true)
        .singleOrNull { candidate -> (candidate.names + candidate.title).any { normalized(it) == title } }
        ?.id?.also { seriesIds.put(title, it) } ?: return null
    return episodePreview(id, false, number)
}
