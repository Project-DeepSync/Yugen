package org.koitharu.kotatsu.scrobbling.discord.ui

internal fun playbackWindow(now: Long, position: Long, duration: Long, speed: Float): LongRange? {
	if (duration <= 0 || position !in 0 until duration || !speed.isFinite() || speed <= 0f) return null
	return (now - (position / speed.toDouble()).toLong())..(now + ((duration - position) / speed.toDouble()).toLong())
}
