package org.koitharu.kotatsu.community

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

class CommunityPreviewTest {
	@Test fun verifyLocalPreview() {
		assumeTrue(InstrumentationRegistry.getArguments().getString("localPreview") == "yes")
		val context = InstrumentationRegistry.getInstrumentation().targetContext
		runBlocking {
			val account = CommunityPrefs.localTester(context)
			val saved = checkNotNull(CommunityPrefs.loadSession(context))
			check(saved.token == account.token)
			check(CommunityPrefs.verify(saved) > 0)
			CommunityClient(saved.server, saved.token).request("forum/preferences")
			Unit
		}
	}
}
