package org.koitharu.kotatsu.cloudstream

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** NiceHttp supplies user-agent defaults. Preserve the plugin's own request headers. */
internal object CloudstreamRequestScope {
	suspend fun <T> call(timeoutMs: Long, block: suspend () -> T): T =
		withContext(Dispatchers.IO) {
			withTimeout(timeoutMs) { block() }
		}

	suspend fun <T> callOrNull(timeoutMs: Long, block: suspend () -> T): T? =
		kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
			withContext(Dispatchers.IO) { block() }
		}
}
