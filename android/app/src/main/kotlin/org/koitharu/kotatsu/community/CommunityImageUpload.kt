package org.koitharu.kotatsu.community

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.math.roundToInt

internal data class UploadImage(val bytes: ByteArray, val mime: String, val originalSize: Int) {
	val needsConfirmation get() = originalSize >= 1_000_000
}

private const val TARGET_BYTES = 320 * 1024
private const val MAX_BYTES = 750 * 1024
private const val SOURCE_LIMIT = 16 * 1024 * 1024

/** Called on the IO dispatcher. Keep small images and animations byte-for-byte. */
internal fun prepareCommunityImage(input: InputStream): UploadImage {
	val bytes = ByteArrayOutputStream().use { out ->
		val chunk = ByteArray(16384)
		while (true) {
			val count = input.read(chunk)
			if (count < 0) break
			if (out.size() + count > SOURCE_LIMIT) throw OversizedImage("Choose an image under 16 MiB.")
			out.write(chunk, 0, count)
		}
		out.toByteArray()
	}
	val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
	BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
	val mime = bounds.outMimeType
	require(bounds.outWidth > 0 && bounds.outHeight > 0 && mime in setOf("image/jpeg", "image/png", "image/webp", "image/gif")) {
		"Choose a JPEG, PNG, WebP or GIF image."
	}
	if (bytes.size <= TARGET_BYTES) return UploadImage(bytes, mime, bytes.size)
	// The VP8X flags contain the animation bit. APNG places acTL before the first IDAT.
	val animated = when (mime) {
		"image/gif" -> true
		"image/webp" -> bytes.size > 20 && bytes.decodeToString(12, 16) == "VP8X" && bytes[20].toInt() and 2 != 0
		"image/png" -> hasAnimationChunk(bytes)
		else -> false
	}
	if (animated) {
		if (bytes.size > MAX_BYTES) throw OversizedImage("Choose a smaller animation. Yugen keeps the animation intact, so it must be under 750 KB.", bytes.size)
		return UploadImage(bytes, mime, bytes.size)
	}

	val options = BitmapFactory.Options().apply { inSampleSize = 1 }
	val longSide = maxOf(bounds.outWidth, bounds.outHeight)
	while (longSide / options.inSampleSize > 3200) options.inSampleSize *= 2
	val source = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: error("Cannot decode this image.")
	var bitmap = source
	try {
		val orientation = runCatching {
			ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
		}.getOrDefault(1)
		val matrix = Matrix().apply {
			if (orientation in listOf(2, 4, 5, 7)) setScale(-1f, 1f)
			postRotate(when (orientation) {
				3, 4 -> 180f
				6, 7 -> 90f
				5, 8 -> -90f
				else -> 0f
			})
			val scale = minOf(1f, 2048f / maxOf(source.width, source.height))
			postScale(scale, scale)
		}
		bitmap = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
		if (bitmap !== source) source.recycle()
		val alpha = bitmap.hasAlpha()
		@Suppress("DEPRECATION")
		val format = if (alpha) Bitmap.CompressFormat.WEBP else Bitmap.CompressFormat.JPEG
		val out = ByteArrayOutputStream()
		while (true) {
			for (quality in intArrayOf(88, 78, 68)) {
				out.reset()
				check(bitmap.compress(format, quality, out)) { "Could not compress image." }
				if (out.size() <= TARGET_BYTES) return UploadImage(out.toByteArray(), if (alpha) "image/webp" else "image/jpeg", bytes.size)
			}
			val smaller = Bitmap.createScaledBitmap(bitmap, (bitmap.width * .75f).roundToInt().coerceAtLeast(1),
				(bitmap.height * .75f).roundToInt().coerceAtLeast(1), true)
			check(smaller !== bitmap) { "Could not reduce image size." }
			bitmap.recycle()
			bitmap = smaller
		}
	} finally {
		bitmap.recycle()
		if (!source.isRecycled) source.recycle()
	}
}

private fun hasAnimationChunk(bytes: ByteArray): Boolean {
	val chunks = java.nio.ByteBuffer.wrap(bytes).apply { position(8) }
	while (chunks.remaining() >= 12) {
		val size = chunks.int
		when (chunks.int) {
			0x6163544c -> return true // acTL
			0x49444154 -> return false // IDAT
		}
		if (size < 0 || size > chunks.remaining() - 4) break
		chunks.position(chunks.position() + size + 4)
	}
	return false
}

internal class OversizedImage(message: String, val size: Int = Int.MAX_VALUE) : Exception(message)
