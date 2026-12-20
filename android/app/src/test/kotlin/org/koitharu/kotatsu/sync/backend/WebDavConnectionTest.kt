package org.koitharu.kotatsu.sync.backend

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import org.koitharu.kotatsu.sync.backend.webdav.WebDavApi
import org.koitharu.kotatsu.sync.backend.webdav.WebDavCredentials

class WebDavConnectionTest {
	@Test fun connectsToAnExplicitOpenCloudFolder() = runBlocking {
		val paths = CopyOnWriteArrayList<String>()
		val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
		server.createContext("/") { request ->
			request.requestBody.use { it.readBytes() }
			paths.add(request.requestMethod + " " + request.requestURI.rawPath)
			val response = """<d:multistatus xmlns:d="DAV:"/>""".toByteArray()
			request.sendResponseHeaders(207, response.size.toLong())
			request.responseBody.use { it.write(response) }
		}
		server.start()
		try {
			val api = WebDavApi { OkHttpClient() }
			val path = "/dav/spaces/123456/Media/Deepsync"
			api.connect(WebDavCredentials("http://localhost:${server.address.port}$path", "local", "test"))
			assertEquals(listOf("PROPFIND $path/"), paths.toList())
		} finally {
			server.stop(0)
		}
	}
}
