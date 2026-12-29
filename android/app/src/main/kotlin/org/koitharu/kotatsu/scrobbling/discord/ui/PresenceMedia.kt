package org.koitharu.kotatsu.scrobbling.discord.ui

internal enum class PresenceMedia(val label: String) {
    MANGA("Reading Manga"),
    WEBTOON("Reading Webtoon"),
    NOVEL("Reading Novel"),
    MOVIE("Watching Movie"),
    ANIME("Watching Anime"),
    SHOW("Watching Show");

    // Use Discord's Playing card for every mode. The state line describes the actual activity.
    val activityType: Int get() = 0

    fun state(progress: String) =
        if (this == MOVIE || progress.isBlank()) label else "$label · $progress"

    companion object {
        fun reading(novel: Boolean, webtoonMode: Boolean, tags: List<String>) = when {
            novel || "novel" in tags || "light novel" in tags || "web novel" in tags -> NOVEL
            "webtoon" in tags || "webtoons" in tags || "long strip" in tags || "longstrip" in tags -> WEBTOON
            "manga" in tags -> MANGA
            webtoonMode -> WEBTOON
            else -> MANGA
        }

        fun watching(tvMovies: Boolean, episodes: Int, tags: List<String>) = when {
            !tvMovies -> ANIME
            tags.any { it in movieTags } -> MOVIE
            tags.any { it in showTags } -> SHOW
            episodes == 1 -> MOVIE
            else -> SHOW
        }

        private val movieTags = setOf("movie", "movies", "film", "films")
        private val showTags = setOf("tv series", "series", "tv show", "tv shows", "miniseries", "show")
    }
}
