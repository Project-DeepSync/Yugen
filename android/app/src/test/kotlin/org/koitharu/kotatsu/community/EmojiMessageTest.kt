package org.koitharu.kotatsu.community

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiMessageTest {
	@Test fun standalone() {
		for (body in listOf("🔥", "❤️ 😭", "👩🏽‍💻", "![:wave:](emoji/wave.gif) 😄 ![:hi:](emoji/hi.png)"))
			assertTrue(body, largeEmojiMessage(body))
	}

	@Test fun providerReferences() {
		assertTrue(largeEmojiMessage(":noto/1f600: :blobs/blobcocoa: :chibi/sleep_64:"))
		assertFalse(largeEmojiMessage("hello :noto/1f600:"))
		assertFalse(largeEmojiMessage(":blobs/../secret:"))
		assertFalse(largeEmojiMessage(":untrusted/1f600:"))
	}

	@Test fun scrollingSections() {
		val animated = List(20) { Glyph("Animated", "value$it", "image", "emoji") }
		val groups = linkedMapOf("Animated" to animated, "Favourites" to emptyList(), "Blobs" to emptyList(), "Community" to emptyList(), "Faces" to emptyList())
		fun starts(closed: Set<String>, expanded: Set<String>) =
			emojiSections(groups, emptyList(), closed, expanded).map { it.start }
		org.junit.Assert.assertEquals(listOf(0, 14, 16, 18, 21), starts(emptySet(), emptySet()))
		org.junit.Assert.assertEquals(listOf(0, 22, 24, 26, 29), starts(emptySet(), setOf("Animated")))
		org.junit.Assert.assertEquals(listOf(0, 1, 3, 4, 7), starts(setOf("Animated", "Blobs"), emptySet()))
	}

	@Test fun inline() {
		for (body in listOf("", "  ", "great 😄", "42", "![:wave:](emoji/wave.gif) hey", "![:hi:](emoji/no.gif)"))
			assertFalse(body, largeEmojiMessage(body))
	}
}
