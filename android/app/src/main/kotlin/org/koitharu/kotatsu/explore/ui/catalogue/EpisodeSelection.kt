package org.koitharu.kotatsu.explore.ui.catalogue

internal data class EpisodeSelection(val index: Int?, val started: Boolean)

// Sources supply episodes in playback order. IDs keep seasons with repeated numbers distinct.
internal fun catalogueEpisode(numbers: List<Float>, index: Int, percent: Float, previous: Float?, tracked: Int): EpisodeSelection {
    val watched = percent >= .9f
    if (index in numbers.indices) {
        val next = if (tracked > 0 && numbers[index] <= tracked && numbers.zipWithNext().all { (a, b) -> a <= b }) {
            numbers.indexOfFirst { it > tracked }
        } else if (watched) index + 1 else index
        return EpisodeSelection(next.takeIf { it in numbers.indices }, true)
    }
    val saved = previous?.takeIf { it.isFinite() && it > 0 }
    if (saved != null || tracked > 0) {
        val target = numbers.indices.firstOrNull {
            if (saved == null) numbers[it] > tracked else numbers[it] > saved || (!watched && numbers[it] == saved)
        }
        return EpisodeSelection(target, true)
    }
    return EpisodeSelection(numbers.indices.firstOrNull { numbers[it] > 0 } ?: numbers.indices.firstOrNull(), false)
}
