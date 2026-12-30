package org.koitharu.kotatsu.anime

import org.junit.Assert.*
import org.junit.Test

class VideoPlatformTest {
	@Test fun identifiesProvidersAndAliases() {
		assertTrue(isVideoPlatform("YouTubeProvider", emptyList(), null))
		assertTrue(isVideoPlatform("Local", listOf("PeerTube"), null))
		assertTrue(isVideoPlatform("Local", emptyList(), listOf(setOf("Video"))))
	}

	@Test fun mixedContentKeepsExistingClassification() {
		assertFalse(isVideoPlatform("Video", emptyList(), listOf(setOf("Movie", "Video"))))
		assertFalse(isVideoPlatform("Anime", emptyList(), null))
	}

	@Test fun channelRequiresAttribution() {
		assertEquals("Studio", channelFrom("A title\nUploader: Studio"))
		assertEquals("@maker", channelFrom("Channel： @maker"))
		assertNull(channelFrom("An ordinary video description"))
	}
}
