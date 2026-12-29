package org.koitharu.kotatsu.explore.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koitharu.kotatsu.explore.ui.adapter.sourceIconInsetPx
import java.io.File

class ExploreSourceKindSelectorTest {

	@Test
	fun `global mode label replaces the redundant source tabs`() {
		val layout = layout("layout_explore_header.xml")
		assertTrue(layout.contains("@+id/text_kind"))
		assertFalse(layout.contains("@+id/tabs_kind"))
	}

	@Test
	fun `source search is single line beside the language filter`() {
		val layout = layout("layout_explore_header.xml")
		val field = layout.substringAfter("<EditText").substringBefore("/>")
		assertTrue(field.contains("@+id/source_query"))
		assertTrue(field.contains("""android:singleLine="true""""))
		assertTrue(field.contains("""android:layout_weight="1""""))
		assertTrue(layout.contains("@+id/button_languages"))
		assertTrue(layout.contains("@+id/no_matches"))
	}

	@Test
	fun `novel icons receive adaptive safe zone inset`() {
		assertEquals(8, sourceIconInsetPx(iconSizePx = 80, isNovel = true))
		assertEquals(4, sourceIconInsetPx(iconSizePx = 40, isNovel = true))
		assertEquals(0, sourceIconInsetPx(iconSizePx = 80, isNovel = false))
	}

	@Test
	fun `manage action uses text and a separate layout switch`() {
		val layout = layout("layout_explore_header.xml")

		assertTrue(layout.contains("""android:text="@string/manage""""))
		assertFalse(layout.contains("""app:icon="@drawable/ic_extension_manage""""))
		assertTrue(layout.contains("@+id/button_layout"))
	}

	private fun layout(name: String): String {
		return sequenceOf(
			File("src/main/res/layout", name),
			File("app/src/main/res/layout", name),
		).firstOrNull(File::isFile)?.readText()
			?: error("Cannot find production layout: $name")
	}
}
