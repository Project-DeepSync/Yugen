package org.koitharu.kotatsu.alternatives.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import org.koitharu.kotatsu.favourites.data.FavouriteEntity

class MigrationIdentityTest {
	@Test fun resolvesImportedIdInsteadOfFreshHash() {
		assertEquals(81L, libraryIdentity(99, listOf(81L)))
		assertEquals(99L, libraryIdentity(99, emptyList()))
	}

	@Test fun ambiguousAliasesNeverSelectAnUnrelatedRow() {
		assertEquals(99L, libraryIdentity(99, listOf(81L, 82L)))
		assertEquals(81L, libraryIdentity(81, listOf(81L, 82L)))
	}

	@Test fun keepsDestinationOrderingAndBothPinsWithoutDuplicatingCategories() {
		val source = FavouriteEntity(81, 4, 2, true, 100, 0)
		val destination = FavouriteEntity(99, 4, 7, false, 200, 0)
		val second = source.copy(categoryId = 8)
		val rows = migratedCategories(listOf(source, second, source.copy(categoryId = 9, deletedAt = 11)), listOf(destination), 99)
		assertEquals(listOf(destination.copy(isPinned = true), second.copy(mangaId = 99)), rows)
		assertEquals(rows, migratedCategories(rows, rows, 99))
	}
}
