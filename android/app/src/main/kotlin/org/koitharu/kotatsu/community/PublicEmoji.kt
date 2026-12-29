package org.koitharu.kotatsu.community

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream

internal val publicReference = Regex(""":(noto|blobs|chibi)/([a-z0-9_]{1,48}):""")

internal enum class PublicPack(val title: String, val url: String, val sha: String, val bytes: Long) {
	BLOBS("Blobs", "https://files.lostluma.net/blobs.zip",
		"d06346748f160d21240a63bd3c90729b69d49551a851bab4a6a3cffc77c1b79e", 31117810),
	CHIBI("Anime & Manga", "https://github.com/yyh-001/dsh-meme-packs/releases/download/deepseek-maojing-v1.0.1/deepseek-maojing-v1.0.1.zip",
		"6152659cf3c3e12aa5b20594169dce0828975aa49541fe7f2b483fd0a7cb3ed9", 10678897);

	private val mutex = Mutex()
	private fun directory(ctx: Context) = File(ctx.noBackupFilesDir, "emoji-${sha.take(12)}")
	fun installed(ctx: Context) = directory(ctx).isDirectory
	fun file(ctx: Context, id: String) = File(directory(ctx), id)

	// Only unpack the audited version. The directory becomes visible once every entry is ready.
	suspend fun install(ctx: Context, progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
		mutex.withLock {
			if (installed(ctx)) return@withLock
			val target = directory(ctx)
			val staging = File(target.parentFile, "${target.name}.tmp")
			val archive = File.createTempFile("pack", ".zip", ctx.cacheDir)
			try {
				val hash = MessageDigest.getInstance("SHA-256")
				val buffer = ByteArray(16384)
				client.newCall(Request.Builder().url(url).build()).execute().use { response ->
					check(response.isSuccessful)
					var total = 0L
					val input = response.body.byteStream()
					archive.outputStream().use { out ->
						while (true) {
							ensureActive()
							val count = input.read(buffer)
							if (count < 0) break
							total += count
							check(total <= bytes)
							hash.update(buffer, 0, count)
							out.write(buffer, 0, count)
							progress(total.toFloat() / bytes)
						}
					}
				}
				check(hash.digest().joinToString("") { "%02x".format(it) } == sha)
				staging.deleteRecursively()
				check(staging.mkdir())
				ZipInputStream(archive.inputStream().buffered()).use { zip ->
					var index = -1
					while (true) {
						ensureActive()
						val entry = zip.nextEntry ?: break
						index++
						if (!entry.name.endsWith(".webp") && !entry.name.endsWith(".gif")) continue
						val id = if (this@PublicPack == BLOBS) entry.name.substringAfterLast('/').substringBefore('.').lowercase()
							else entry.name.split('/')[1] + "_" + index
						check(id.matches(Regex("[a-z0-9_]{1,48}")))
						File(staging, id).outputStream().use { zip.copyTo(it) }
					}
				}
				val expected = publicCatalog(ctx).filter { it.category == title }
				check(expected.isNotEmpty() && expected.all { File(staging, it.value.substringAfter('/').dropLast(1)).length() > 0 })
				check(staging.renameTo(target))
			} finally {
				archive.delete()
				staging.deleteRecursively()
			}
		}
	}
	companion object {
		private val client by lazy { OkHttpClient.Builder().followSslRedirects(false).build() }
	}
}

@Volatile private var catalogCache: List<Glyph>? = null

internal suspend fun publicCatalog(ctx: Context): List<Glyph> = catalogCache ?: withContext(Dispatchers.IO) {
	ctx.assets.open("emoji-packs.txt").bufferedReader().useLines { lines ->
		lines.map { line ->
			val (source, id, label) = line.split('|', limit = 3)
			val pack = PublicPack.entries.find { it.name.lowercase() == source }
			val image = pack?.file(ctx, id) ?: "https://fonts.gstatic.com/s/e/notoemoji/latest/$id/512.webp"
			Glyph(pack?.title ?: "Animated", ":$source/$id:", image, label)
		}.toList().also { catalogCache = it }
	}
}
