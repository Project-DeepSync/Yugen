package org.koitharu.kotatsu.scrobbling.common.domain

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.koitharu.kotatsu.scrobbling.common.data.ScrobblingEntity
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblingInfo

class TrackerRemovalTest {
	private val info = ScrobblingInfo(ScrobblerService.ANILIST, 10, 30, null, 12, 0, null, 0f, "Test", "", null, "")
	private val entry = ScrobblingEntity(info.scrobbler.id, 20, 10, 30, null, 12, null, 0f)

	@Test fun unlinkDoesNotDeleteRemote() = runBlocking {
		var local = 0L
		removeTrackerBinding(info, entry, false, { fail() }, { local = it })
		assertEquals(10L, local)
	}

	@Test fun deleteBeforeUnlink() = runBlocking {
		val calls = mutableListOf<Long>()
		removeTrackerBinding(info, entry, true, { calls.add(it.id.toLong()) }, { calls.add(it) })
		assertEquals(listOf(20L, 10L), calls)
	}

	@Test fun remoteFailureKeepsBinding() = runBlocking {
		val failure = runCatching { removeTrackerBinding(info, entry, true, { error("offline") }, { fail() }) }
		assertEquals("offline", failure.exceptionOrNull()?.message)
	}

	@Test fun changedTrackerOrTitleCannotDelete() = runBlocking {
		for (stale in listOf(info.copy(targetId = 99), info.copy(scrobbler = ScrobblerService.MAL), info.copy(mangaId = 1))) {
			val result = runCatching { removeTrackerBinding(stale, entry, true, { fail() }, { fail() }) }
			assertTrue(result.exceptionOrNull() is IllegalStateException)
		}
	}
}
