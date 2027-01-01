package org.koitharu.kotatsu.scrobbling.discord.data

/** One schedule across reader, player and test. Times use elapsed realtime. */
internal class RpcRecovery {
	var next = 0L
		private set
	private var failures = 0

	fun sent(now: Long) {
		next = now + 16_000L
	}

	fun acknowledged() {
		failures = 0
	}

	fun failed(now: Long, rejection: Boolean, rateLimited: Boolean): Long {
		val base = when {
			rateLimited -> 60_000L
			rejection -> 30_000L
			else -> 5_000L
		}
		next = maxOf(next, now + (base shl failures).coerceAtMost(300_000L))
		failures = (failures + 1).coerceAtMost(6)
		return next - now
	}
}

internal class RpcSessionPolicy {
	// An acknowledged session needs no repeat sends. Only recheck local privacy settings.
	suspend fun awaitLoss(lost: kotlinx.coroutines.Job, allowed: () -> Boolean): Boolean {
		while (allowed()) {
			if (kotlinx.coroutines.withTimeoutOrNull(15_000L) { lost.join(); true } == true) return true
		}
		return false
	}

	// A late failure from a superseded chapter must not clear the current one.
	fun appliesToSession(nonce: String?, latest: String?): Boolean =
		nonce.isNullOrBlank() || nonce == latest
}
