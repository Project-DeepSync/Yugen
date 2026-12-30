package org.koitharu.kotatsu.reader.ui

import org.koitharu.kotatsu.core.model.LocalMangaSource
import org.koitharu.kotatsu.parsers.model.MangaChapter

// A download can contain only part of a series. The archive URL identifies the
// storage location, while the preserved chapter ID identifies the source entry.
internal fun MangaChapter.discussionChapter(originals: List<MangaChapter>?): MangaChapter? {
    val original = if (source == LocalMangaSource) {
        originals?.singleOrNull { it.id == id } ?: return null
    } else this
    return original.takeIf { it.source != LocalMangaSource && it.url.isNotBlank() }
}

internal val MangaChapter.discussionNumber: Float?
    get() = number.takeIf { it.isFinite() && it > 0f }
