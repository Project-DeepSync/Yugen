package org.koitharu.kotatsu.anime

private val platform = Regex("""(?i)\b(youtube|invidious|piped|peertube|dailymotion|vimeo|odysee|rumble)(?:provider|plugin)?\b""")

internal fun isVideoPlatform(name: String, sources: List<String>, types: List<Set<String>>?): Boolean {
	val declared = types.orEmpty().flatten().map { it.lowercase() }.toSet() - "nsfw"
	return declared == setOf("video") || (sources + name).any(platform::containsMatchIn)
}

internal fun channelFrom(description: String?): String? = description?.lineSequence()
	?.map { it.trim() }?.firstNotNullOfOrNull {
		Regex("""(?i)^(?:channel|uploader|uploaded by|creator|author|publisher|by)\s*[:：]\s*(.{1,80})$""")
			.matchEntire(it)?.groupValues?.get(1)?.trim()
	}
