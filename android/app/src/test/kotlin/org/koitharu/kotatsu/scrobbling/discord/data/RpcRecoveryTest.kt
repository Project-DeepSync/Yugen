package org.koitharu.kotatsu.scrobbling.discord.data

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.advanceTimeBy

class RpcRecoveryTest {
	@Test fun rapidLossHonorsSendSpacing() {
		val policy = RpcRecovery()
		policy.sent(100)
		assertEquals(15_000L, policy.failed(1100, false, false))
	}

	@Test fun failuresBackOffAndAcknowledgementResetsDelay() {
		val policy = RpcRecovery()
		assertEquals(5_000L, policy.failed(0, false, false))
		assertEquals(10_000L, policy.failed(5000, false, false))
		policy.acknowledged()
		assertEquals(5_000L, policy.failed(15000, false, false))
	}

	@Test fun rejectedUpdatesWaitLonger() {
		assertEquals(30_000L, RpcRecovery().failed(0, true, false))
		val policy = RpcRecovery()
		assertEquals(60_000L, policy.failed(0, true, true))
		repeat(10) { policy.failed(policy.next, true, true) }
		assertEquals(300_000L, policy.failed(policy.next, true, true))
	}
}

class RpcSessionPolicyTest {
	@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
	@Test fun healthySessionWaitsForRealDisconnect() = runTest {
		val lost = Job()
		val waiting = async { RpcSessionPolicy().awaitLoss(lost) { true } }
		advanceTimeBy(30 * 60_000L)
		assertEquals(false, waiting.isCompleted)
		lost.complete()
		assertEquals(true, waiting.await())
	}

	@Test fun stopInsteadOfReconnectingWhenSharingDisabled() = runTest {
		var allowed = true
		val waiting = async { RpcSessionPolicy().awaitLoss(Job()) { allowed } }
		kotlinx.coroutines.delay(1000)
		allowed = false
		assertEquals(false, waiting.await())
	}

	@Test fun acceptLateAndUnscopedErrorsButIgnoreSupersededRequests() {
		val policy = RpcSessionPolicy()
		assertEquals(true, policy.appliesToSession(null, "new"))
		assertEquals(true, policy.appliesToSession("new", "new"))
		assertEquals(false, policy.appliesToSession("old", "new"))
	}
}
