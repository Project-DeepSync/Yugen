package org.koitharu.kotatsu.reader.ui.epub

import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.SpannedString
import org.json.JSONArray
import org.jsoup.nodes.Document
import org.koitharu.kotatsu.core.prefs.AppSettings
import java.text.BreakIterator

/**
 * Text the reader never shows. Two sources feed it:
 *
 *  - snippets the user excluded by selecting text (stored in [AppSettings.novelExclusions]); every
 *    occurrence in every chapter is cut out, whatever the spacing or line wrapping around it;
 *  - the smart filter, which cuts advertisement sentences ("Read the latest chapters at site.com",
 *    "Support us on Patreon", star-rating prompts) out of paragraphs, so an ad glued onto a real
 *    paragraph takes only its own words with it. A site named in an excluded snippet is learned, and
 *    short sentences that mention it are cut too, however the ad is worded.
 *
 * It runs on the parsed chapter, so pagination, highlights, search and read-aloud all see the cleaned text.
 */
object NovelExclusions {

	private const val MIN_SNIPPET_CHARS = 4
	private const val MAX_SENTENCE_FOR_SITE = 200
	private const val WHOLE_SENTENCE_LIMIT = 140
	private const val CUE_LOOKBACK = 80
	private const val BARE_DOMAIN_LIMIT = 60
	private const val STAR_AD_LIMIT = 160

	// ---------------------------------------------------------------------------------------------
	// Stored list
	// ---------------------------------------------------------------------------------------------

	fun load(settings: AppSettings): List<String> = runCatching {
		val array = JSONArray(settings.novelExclusions)
		(0 until array.length()).map { array.getString(it) }.filter { it.isNotBlank() }
	}.getOrDefault(emptyList())

	private fun save(settings: AppSettings, list: List<String>) {
		val array = JSONArray()
		list.forEach(array::put)
		settings.novelExclusions = array.toString()
	}

	/** False when the text is too short to exclude safely or is already excluded. */
	fun add(settings: AppSettings, text: String): Boolean {
		val snippet = text.collapseSpaces()
		if (snippet.count { it.isLetterOrDigit() } < MIN_SNIPPET_CHARS) return false
		val list = load(settings)
		if (list.any { it.equals(snippet, ignoreCase = true) }) return false
		save(settings, list + snippet)
		return true
	}

	fun remove(settings: AppSettings, text: String) = save(settings, load(settings).filterNot { it == text })

	fun clear(settings: AppSettings) = save(settings, emptyList())

	/** Changes whenever what a chapter parses to would change, so the reader knows to load chapters again. */
	fun key(settings: AppSettings): String =
		(if (settings.isNovelSmartExcludeEnabled) "s" else "-") + load(settings).hashCode()

	// ---------------------------------------------------------------------------------------------
	// Applying it
	// ---------------------------------------------------------------------------------------------

	class Rules internal constructor(
		internal val snippets: List<Regex>,
		internal val smart: Boolean,
		internal val sites: List<Regex>,
	)

	/** Null when nothing is excluded and the smart filter is off, so chapters skip the work entirely. */
	fun rules(settings: AppSettings): Rules? {
		val list = load(settings)
		val smart = settings.isNovelSmartExcludeEnabled
		if (list.isEmpty() && !smart) return null
		val sites = list.flatMap { snippet -> DOMAIN.findAll(snippet).map { it.groupValues[1] }.toList() }
			.map { label -> label.filter(Char::isLetterOrDigit).lowercase() }
			.filter { it.length >= 5 }
			.distinct()
			// "novel fire", "Novel-Fire" and "NovelFire" are the same site.
			.map { site -> Regex(site.map { Regex.escape(it.toString()) }.joinToString("[^A-Za-z0-9]{0,2}"), RegexOption.IGNORE_CASE) }
		return Rules(list.map(::snippetRegex), smart, sites)
	}

	/** Removes ad links before the markup is flattened into text. */
	fun cleanDocument(document: Document, rules: Rules) {
		if (!rules.smart) return
		document.select("a[href]").forEach { link ->
			val href = link.attr("href")
			if (!href.startsWith("http", ignoreCase = true)) return@forEach
			val text = link.text().trim()
			if (text.isEmpty() || text.length > 120) return@forEach
			if (DOMAIN.containsMatchIn(text) || adRange(text, rules) != null) link.remove()
		}
	}

	fun clean(text: Spanned, rules: Rules): Spanned {
		val builder = SpannableStringBuilder(text)
		for (regex in rules.snippets) {
			for (match in regex.findAll(builder).toList().asReversed()) {
				deleteAndTidy(builder, match.range.first, match.range.last + 1)
			}
		}
		if (rules.smart) removeAds(builder, rules)
		return SpannedString(builder)
	}

	private fun removeAds(builder: SpannableStringBuilder, rules: Rules) {
		// Paragraphs, found first and handled from the end so earlier offsets stay valid while deleting.
		val paragraphs = ArrayList<IntRange>()
		var start = 0
		while (start <= builder.length) {
			val newline = builder.indexOf('\n', start)
			val end = if (newline < 0) builder.length else newline
			if (end > start) paragraphs += start until end
			if (newline < 0) break
			start = newline + 1
		}
		for (paragraph in paragraphs.asReversed()) {
			val text = builder.substring(paragraph.first, paragraph.last + 1)
			if (!hasSignal(text, rules)) continue
			val breaker = BreakIterator.getSentenceInstance()
			breaker.setText(text)
			val sentences = ArrayList<IntRange>()
			var from = breaker.first()
			var to = breaker.next()
			while (to != BreakIterator.DONE) {
				if (to > from) sentences += from until to
				from = to
				to = breaker.next()
			}
			for (sentence in sentences.asReversed()) {
				val part = adRange(text.substring(sentence.first, sentence.last + 1), rules) ?: continue
				val absolute = paragraph.first + sentence.first
				deleteAndTidy(builder, absolute + part.first, absolute + part.last + 1)
			}
		}
	}

	/** Cheap test that lets paragraphs without anything ad-like skip sentence splitting. */
	private fun hasSignal(text: String, rules: Rules): Boolean =
		DOMAIN.containsMatchIn(text) || STAR.containsMatchIn(text) || PROMO.containsMatchIn(text) ||
			READ_HERE.containsMatchIn(text) || rules.sites.any { it.containsMatchIn(text) }

	/**
	 * Which part of [sentence] is an advertisement, as a range into it, or null when it is story.
	 * A short ad sentence goes whole; an ad glued to the end of a long sentence goes from its cue word on.
	 */
	internal fun adRange(sentence: String, rules: Rules): IntRange? {
		val length = sentence.trim().length
		if (length == 0) return null
		val flag: Int = run {
			READ_HERE.find(sentence)?.let { return@run it.range.first }
			PROMO.find(sentence)?.let { return@run it.range.first }
			val star = STAR.find(sentence)
			if (star != null && length <= STAR_AD_LIMIT && STAR_CUE.containsMatchIn(sentence)) return@run star.range.first
			val domain = DOMAIN.find(sentence)
			if (domain != null && (length <= BARE_DOMAIN_LIMIT || CUE.containsMatchIn(sentence))) return@run domain.range.first
			if (length <= MAX_SENTENCE_FOR_SITE) {
				rules.sites.firstNotNullOfOrNull { it.find(sentence) }?.let { return@run it.range.first }
			}
			return null
		}
		if (length <= WHOLE_SENTENCE_LIMIT) return sentence.indices
		val window = sentence.substring(maxOf(0, flag - CUE_LOOKBACK), flag + 1)
		val cue = CUE_START.findAll(window).lastOrNull()
		val from = if (cue != null) maxOf(0, flag - CUE_LOOKBACK) + cue.range.first else flag
		return from until sentence.length
	}

	/** Deletes [start, end), and the whole line with it when nothing but blanks is left on it. */
	private fun deleteAndTidy(builder: SpannableStringBuilder, start: Int, end: Int) {
		if (start >= end || end > builder.length) return
		builder.delete(start, end)
		val lineStart = builder.lastIndexOf('\n', start - 1) + 1
		val newline = builder.indexOf('\n', start)
		val lineEnd = if (newline < 0) builder.length else newline
		val isBlank = (lineStart until lineEnd).all { builder[it].isWhitespace() }
		if (!isBlank) return
		when {
			lineEnd < builder.length -> builder.delete(lineStart, lineEnd + 1)
			lineStart > 0 -> builder.delete(lineStart - 1, lineEnd)
			else -> builder.delete(lineStart, lineEnd)
		}
	}

	private fun snippetRegex(snippet: String): Regex {
		val body = snippet.collapseSpaces().split(' ').joinToString("[\\s\\u00a0]+") { Regex.escape(it) }
		// A snippet that starts or ends mid-word must not eat the neighbouring word's letters.
		val before = if (snippet.first().isLetterOrDigit()) "(?<![\\p{L}\\p{N}])" else ""
		val after = if (snippet.last().isLetterOrDigit()) "(?![\\p{L}\\p{N}])" else ""
		return Regex(before + body + after, RegexOption.IGNORE_CASE)
	}

	private fun String.collapseSpaces(): String = trim().replace(Regex("[\\s\\u00a0]+"), " ")

	private const val TLDS = "com|net|org|io|cc|xyz|site|app|info|club|top|vip|online|live|novel|me|co|to|ws|tv|pro"
	private val DOMAIN = Regex("\\b([A-Za-z0-9][A-Za-z0-9-]{3,})\\s?(?:\\.|\\s+dot\\s+)(?:$TLDS)\\b|\\bwww\\.|https?://")
	private val STAR = Regex("[\\u2605\\u2606\\u2B50\\u2729\\u272A]|\\uD83C\\uDF1F")
	private val STAR_CUE = Regex("rate|vote|review|read|star|support|favou?rite|bookmark|follow|click|tap|please", RegexOption.IGNORE_CASE)
	private val CUE = Regex(
		"read|visit|latest|newest|updated|chapters?|novel|support|translat|follow|join|bookmark|vote|rate|review|" +
			"patreon|discord|donate|original|source|website|site|click|official|only|free|more|here",
		RegexOption.IGNORE_CASE,
	)
	private val CUE_START = Regex(
		"\\b(?:please\\s+|kindly\\s+)?(?:read|continue reading|visit|find|get|support|follow|join|check out|enjoy)\\b",
		RegexOption.IGNORE_CASE,
	)
	private val PROMO = Regex(
		listOf(
			"\\b(?:please\\s+)?(?:support|follow|join)\\s+(?:us|our|the\\s+(?:author|translators?|team))\\b[^.]{0,60}\\b(?:on|at|via|by|with)\\b",
			"\\b(?:rate|vote|review|bookmark)\\s+(?:this|the|our)\\s+(?:novel|story|book|series|chapter)\\b",
			"\\bplease\\s+(?:bookmark|vote|rate|share|support|review)\\b",
			"\\bif\\s+you\\s+(?:like|enjoy|love)\\s+this\\s+(?:novel|story|chapter|series)\\b",
			"\\bthis\\s+chapter\\s+(?:is\\s+|was\\s+)?(?:updated|translated|provided|brought|first\\s+published)\\s+(?:by|on|at|to\\s+you)\\b",
			"\\b(?:read|find)\\s+(?:the\\s+)?(?:latest|newest|more|full|updated)\\s+(?:chapters?|novels?|stories|releases?)\\b[^.]{0,40}\\b(?:at|on|in|here|from)\\b",
			"\\bchapter\\s+updates?\\s+(?:at|on)\\b",
		).joinToString("|"),
		RegexOption.IGNORE_CASE,
	)

	/** "Read here", "Please continue reading on our site": the whole sentence is the ad. */
	private val READ_HERE = Regex(
		"^\\W*(?:please\\s+)?(?:read|continue\\s+reading)(?:\\s+(?:more|free|now|latest|newest|full))*\\s+" +
			"(?:here|on\\s+our\\s+(?:site|website)|at\\s+our\\s+(?:site|website))\\W*$",
		RegexOption.IGNORE_CASE,
	)
}
