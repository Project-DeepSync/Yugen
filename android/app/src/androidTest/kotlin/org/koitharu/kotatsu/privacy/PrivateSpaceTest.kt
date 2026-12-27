package org.koitharu.kotatsu.privacy

import android.content.ContextWrapper
import android.os.Bundle
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.db.entity.MangaEntity
import org.koitharu.kotatsu.core.model.ContentWarning
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.favourites.data.FavouriteCategoryEntity
import org.koitharu.kotatsu.favourites.data.FavouriteEntity
import org.koitharu.kotatsu.history.data.HistoryEntity
import org.koitharu.kotatsu.mihon.MihonExtensionLoader
import org.koitharu.kotatsu.sync.backend.SecretStore
import java.io.File

class PrivateSpaceTest {
	private val context = InstrumentationRegistry.getInstrumentation().targetContext
	private fun db() = Room.inMemoryDatabaseBuilder(context, MangaDatabase::class.java).build()

	@Test fun opFollowsOriginalAuthorAcrossNestedReplies() {
		val roots = listOf(org.json.JSONObject("""{"id":1,"userId":10,"replies":[{"id":2,"userId":20,"replies":[{"id":3,"userId":10}]}]}"""),
			org.json.JSONObject("""{"id":4,"userId":30}"""))
		assertEquals(listOf(10L, 10L, 10L, 30L), org.koitharu.kotatsu.community.commentRows(roots, emptyList()).map { it.opId })
		assertEquals(listOf(11L, 11L), org.koitharu.kotatsu.community.commentRows(roots, listOf(1L), opId = 11L).map { it.opId })
	}

	@Test fun sourceFlags() {
		val key = "tachiyomi.extension.nsfw"
		assertTrue(MihonExtensionLoader.readNsfwFlag(Bundle().apply { putBoolean(key, true) }))
		assertTrue(MihonExtensionLoader.readNsfwFlag(Bundle().apply { putString(key, "1") }))
		assertFalse(MihonExtensionLoader.readNsfwFlag(Bundle().apply { putInt(key, 0) }))
	}

	@Test fun separatePinsAndColdStart() {
		val isolated = object : ContextWrapper(context) {
			override fun getSharedPreferences(name: String?, mode: Int) = context.getSharedPreferences("space-test", mode)
			override fun getNoBackupFilesDir() = File(context.cacheDir, "space-test")
		}
		val prefs = isolated.getSharedPreferences(null, 0)
		prefs.edit().clear().commit()
		val settings = AppSettings(isolated)
		val normal = db()
		try {
			val space = PrivateSpace(isolated, normal, settings, SecretStore(isolated))
			assertTrue(runCatching { space.configure("123456", "123456") }.isFailure)
			space.configure("123456", "654321")
			assertEquals(false, space.checkPin("123456"))
			assertEquals(true, space.checkPin("654321"))
			assertNull(space.checkPin("000000"))
			settings.inPrivateSpace = true
			assertFalse(AppSettings(isolated).inPrivateSpace)
			val library = space.active
			try {
				assertNotSame(normal, library)
				runBlocking { assertTrue(library.getHistoryDao().findAllIds().isEmpty()) }
				settings.inPrivateSpace = false
				assertSame(normal, space.active)
			} finally {
				library.close()
			}
			settings.contentFilter = ContentWarning.NSFW
			AdultFilterTimeout(settings)
			assertEquals(ContentWarning.NSFW, settings.contentFilter)
			prefs.edit().putString(AppSettings.KEY_ADULT_TIMEOUT, "30000").commit()
			AdultFilterTimeout(settings)
			assertEquals(ContentWarning.MIXED, settings.contentFilter)
			InstrumentationRegistry.getInstrumentation().runOnMainSync {
				val activity = android.app.Activity()
				val timer = AdultFilterTimeout(settings)
				timer.onActivityStarted(activity)
				settings.contentFilter = ContentWarning.NSFW
				timer.onActivityStopped(activity)
				timer.onActivityStarted(activity)
				assertEquals(ContentWarning.NSFW, settings.contentFilter)
				prefs.edit().putString(AppSettings.KEY_ADULT_TIMEOUT, "0").apply()
				timer.onActivityStopped(activity)
				assertEquals(ContentWarning.MIXED, settings.contentFilter)
			}
		} finally {
			normal.close()
			prefs.edit().clear().commit()
			isolated.noBackupFilesDir.deleteRecursively()
		}
	}

	@Test fun nestedCategoryAndProgressRoundTrip() = runBlocking {
		val normal = db()
		val privateDb = db()
		try {
			val category = FavouriteCategoryEntity(0, 1, 1, "Test", "NEWEST", false, false, true, 0)
			val dao = normal.getFavouriteCategoriesDao()
			val parent = dao.insert(category)
			val child = dao.insert(category.copy(title = "Child", parentId = parent.toInt()))
			val manga = MangaEntity(1, "Sample", null, "/m", "https://example.invalid", 0f, false, null, "", null, null, null, null, "TEST", null)
			normal.getMangaDao().upsert(manga, emptyList())
			normal.getFavouritesDao().insert(FavouriteEntity(1, child, 1, false, 1, 0))
			val progress = HistoryEntity(1, 1, 1, 42, 1, 0f, .5f, 0, 2)
			normal.getHistoryDao().upsertForSync(progress)
			moveLibraryEntry(normal, privateDb, SpaceEntry(parent, "Test", true))
			assertNull(normal.getHistoryDao().find(1))
			assertTrue(normal.transferChoices().isEmpty())
			assertEquals(progress, privateDb.getHistoryDao().find(1))
			val moved = privateDb.transferChoices().single { it.name == "Test" }
			normal.getHistoryDao().upsertForSync(progress.copy(page = 2))
			assertTrue(runCatching { moveLibraryEntry(privateDb, normal, moved) }.isFailure)
			assertEquals(progress, privateDb.getHistoryDao().find(1))
			normal.getHistoryDao().delete(1)
			moveLibraryEntry(privateDb, normal, moved)
			assertEquals(progress, normal.getHistoryDao().find(1))
			assertEquals(3, normal.transferChoices().size)
			assertTrue(privateDb.transferChoices().isEmpty())
		} finally {
			normal.close()
			privateDb.close()
		}
	}
}
