package org.koitharu.kotatsu.metadata

import org.koitharu.kotatsu.scrobbling.common.domain.MetadataKinds

/**
 * A tag people filter by that is not one of AniList's genres (BL, Yaoi, Reverse Harem, Isekai...).
 *
 * @param label what the filter chip says, and the term kept in [DiscoverFilters.include] / [DiscoverFilters.exclude]
 * @param anilist the AniList tag it filters on
 * @param aliases other names trackers and sources use for the same thing, so MAL, MangaBaka and the
 * suggestions blacklist (which compare names) still recognise it
 * @param suggest plain names offered when typing into the suggestions' excluded genres
 */
class DiscoverTag(
	val label: String,
	val anilist: String,
	val aliases: Set<String> = emptySet(),
	val suggest: List<String> = listOf(label),
) {
	/** Every name this tag goes by, lower case with straight apostrophes, for comparing. */
	val names: Set<String> = (aliases + label + anilist + suggest).mapTo(HashSet()) { DiscoverTags.clean(it) }
}

object DiscoverTags {

	private val curated = listOf(
		DiscoverTag(
			label = "Boys' Love (BL / Yaoi)",
			anilist = "Boys' Love",
			aliases = MetadataKinds.bl,
			suggest = listOf("Boys' Love", "BL", "Yaoi", "Shounen Ai"),
		),
		DiscoverTag(
			label = "Girls' Love (GL / Yuri)",
			anilist = "Girls' Love",
			aliases = MetadataKinds.gl,
			suggest = listOf("Girls' Love", "GL", "Yuri", "Shoujo Ai"),
		),
		DiscoverTag("Male Harem", "Male Harem", setOf("reverse harem", "male harem")),
		DiscoverTag("Female Harem", "Female Harem", setOf("harem", "female harem")),
		DiscoverTag("Isekai", "Isekai"),
		DiscoverTag("Reincarnation", "Reincarnation"),
		DiscoverTag("Villainess", "Villainess"),
		DiscoverTag("Time Loop", "Time Loop"),
		DiscoverTag("Love Triangle", "Love Triangle"),
		DiscoverTag("Tragedy", "Tragedy"),
		DiscoverTag("Gore", "Gore"),
		DiscoverTag("Survival", "Survival"),
		DiscoverTag("Super Power", "Super Power"),
		DiscoverTag("Magic", "Magic"),
		DiscoverTag("Martial Arts", "Martial Arts"),
		DiscoverTag("School", "School"),
		DiscoverTag("Military", "Military"),
		DiscoverTag("Video Games", "Video Games"),
		DiscoverTag("Shounen", "Shounen"),
		DiscoverTag("Shoujo", "Shoujo"),
		DiscoverTag("Seinen", "Seinen"),
		DiscoverTag("Josei", "Josei"),
	)

	val all = (curated + (standardTags + adultTags).map { DiscoverTag(it, it) }).distinctBy { it.anilist }
	private val byLabel = all.associateBy { it.label } + all.associateBy { it.anilist } +
		mapOf("Harem" to all.first { it.anilist == "Female Harem" }, "Reverse Harem" to all.first { it.anilist == "Male Harem" })

	fun options(query: String, selected: Set<String>, adultAllowed: Boolean, limit: Int): List<String> {
		val term = query.trim()
		val available = all.asSequence().filter { adultAllowed || it.anilist !in adultTags }
			.filter { term.isEmpty() || it.names.any { name -> name.contains(term, true) } }
			.map { it.label }.take(limit).toList()
		return (selected.filter { find(it) != null && (adultAllowed || it !in adultTags) } + available).distinct()
	}

	fun find(label: String): DiscoverTag? = byLabel[label]

	/** Whether a title carrying these genres / tags matches [term], a genre or a tag label from the filter. */
	fun matches(term: String, genres: List<String>, tags: List<String>): Boolean {
		val names = find(term)?.names ?: setOf(clean(term))
		return (genres.asSequence() + tags.asSequence()).any { clean(it) in names }
	}

	/** Every name that means the same as [word], or just [word] when it is not a known tag. */
	fun synonymsOf(word: String): Set<String> {
		val key = clean(word)
		return all.firstOrNull { key in it.names }?.names ?: setOf(key)
	}

	/** Every genre and tag name the excluded-genres field can complete, genres first. */
	val vocabulary: List<String> = DISCOVER_GENRES + all.flatMap { it.suggest }

	internal fun clean(name: String) = name.trim().lowercase().replace('\u2019', '\'')
}

internal fun matchesHomeTerms(
	terms: List<String>, include: Set<String>, exclude: Set<String>, hideAdult: Boolean, adult: Boolean = false,
): Boolean {
	if (hideAdult && (adult || terms.any { it.trim().lowercase() in adultLabels })) return false
	return include.all { DiscoverTags.matches(it, terms, emptyList()) } &&
		exclude.none { DiscoverTags.matches(it, terms, emptyList()) }
}

private val adultLabels = adultTags.mapTo(mutableSetOf()) { it.lowercase() } +
	setOf("hentai", "adult", "erotica", "smut", "18+", "nsfw", "pornographic", "porn", "explicit")
