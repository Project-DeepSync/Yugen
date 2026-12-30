package org.koitharu.kotatsu.details.ui.scrobbling

import org.junit.Assert.*
import org.junit.Test
import org.koitharu.kotatsu.scrobbling.common.domain.model.*

class ProgressGroupsTest {
	private val ani = ScrobblingInfo(ScrobblerService.ANILIST, 1L, 5L, null, 46, 60, null, 0f, "", "", null, "")
	private val baka = ani.copy(scrobbler = ScrobblerService.MANGABAKA, rating = .8f, status = ScrobblingStatus.READING)
	private val mal = ani.copy(scrobbler = ScrobblerService.MAL, chapter = 45)

	@Test fun matchingProgressSharesOnlyOneGroup() {
		assertEquals(listOf(listOf(ani, baka), listOf(mal)), listOf(ani, mal, baka).progressGroups())
		assertTrue(listOf(ani, baka).stillMatches(listOf(baka, mal, ani), 1L))
	}

	@Test fun changedLinksAndProgressRejectTheEdit() {
		val group = listOf(ani, baka)
		assertFalse(group.stillMatches(listOf(ani), 1L))
		assertFalse(group.stillMatches(listOf(ani, baka.copy(chapter = 44)), 1L))
		assertFalse(group.stillMatches(listOf(ani.copy(targetId = 6L), baka), 1L))
		assertFalse(group.stillMatches(group, 2L))
	}
}
