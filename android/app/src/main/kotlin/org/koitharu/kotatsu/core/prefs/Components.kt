package org.koitharu.kotatsu.core.prefs

import android.content.Context
import android.graphics.Typeface
import org.json.JSONObject
import java.io.File

/** Declarative components never execute code or request permissions. */
object Components {
	@Volatile var font: Typeface? = null
		private set
	@Volatile var icons = emptyMap<String, List<String>>()
		private set
	@Volatile var motion: Motion? = null
		private set
	data class Motion(val duration: Long, val scale: Float, val alpha: Float, val rotation: Float)

	private fun directory(ctx: Context) = File(ctx.filesDir, "visual-components").apply { mkdirs() }
	private fun file(ctx: Context, kind: String) = File(directory(ctx), kind)
	private fun decode(kind: String, file: File): () -> Unit {
		if (kind == "font") {
			val type = requireNotNull(Typeface.Builder(file).build())
			return { font = type }
		}
		require(file.length() <= 65536)
		val o = JSONObject(file.readText())
		require(o.getInt("version") == 1 && o.getString("type") == kind)
		if (kind == "icons") {
			val glyphs = o.getJSONObject("glyphs")
			val result = glyphs.keys().asSequence().associateWith { key ->
				require(NavItem.entries.any { it.name == key })
				val rows = glyphs.getJSONArray(key)
				val size = rows.length()
				require(size in 8..32)
				List(size) { i -> rows.getString(i).also { row ->
					require(row.length == size && row.all { it == '.' || it == '#' })
				} }.also { require(it.any { row -> '#' in row }) }
			}
			require(result.isNotEmpty())
			return { icons = result }
		}
		require(kind == "motion")
		val m = Motion(o.getLong("durationMs"), o.getDouble("scale").toFloat(),
			o.getDouble("alpha").toFloat(), o.optDouble("rotation", 0.0).toFloat())
		require(m.duration in 60..800 && m.scale in .5f..1f && m.alpha in 0f..1f && m.rotation in -12f..12f)
		return { motion = m }
	}

	private var loaded = false
	@Synchronized fun load(ctx: Context) {
		if (loaded) return
		loaded = true
		for (kind in listOf("icons", "motion", "font")) {
			val path = file(ctx, kind)
			if (path.isFile) runCatching { decode(kind, path).invoke() }
		}
	}

	@Synchronized fun install(ctx: Context, kind: String, uri: android.net.Uri) {
		require(uri.scheme == "content" && kind in listOf("font", "icons", "motion"))
		val tmp = File.createTempFile("import", ".tmp", directory(ctx))
		try {
			requireNotNull(ctx.contentResolver.openInputStream(uri)).use { input ->
				tmp.outputStream().use { output ->
					val buffer = ByteArray(8192)
					var size = 0
					while (true) {
						val n = input.read(buffer)
						if (n < 0) break
						size += n
						require(size <= if (kind == "font") 12 * 1024 * 1024 else 65536)
						output.write(buffer, 0, n)
					}
				}
			}
			val activate = decode(kind, tmp)
			check(tmp.renameTo(file(ctx, kind)))
			activate()
		} finally { tmp.delete() }
	}

	@Synchronized fun remove(ctx: Context, kind: String) {
		require(kind in listOf("font", "icons", "motion"))
		val f = file(ctx, kind)
		check(!f.exists() || f.delete())
		when (kind) {
			"font" -> font = null
			"icons" -> icons = emptyMap()
			"motion" -> motion = null
		}
	}
}
