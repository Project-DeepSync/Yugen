package org.koitharu.kotatsu.community

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class CommunityUploadTest {
	@Test fun confirmationUsesOriginalSize() {
		assertFalse(UploadImage(byteArrayOf(), "image/jpeg", 999999).needsConfirmation)
		assertTrue(UploadImage(byteArrayOf(), "image/jpeg", 1000000).needsConfirmation)
	}

	@Test fun largePhotoKeepsAspectRatio() {
		val random = java.util.Random(1)
		val source = Bitmap.createBitmap(IntArray(1600 * 800) { random.nextInt() or 0xff000000.toInt() },
			1600, 800, Bitmap.Config.ARGB_8888)
		val out = ByteArrayOutputStream()
		source.compress(Bitmap.CompressFormat.JPEG, 100, out)
		source.recycle()
		val result = prepareCommunityImage(out.toByteArray().inputStream())
		assertTrue(result.needsConfirmation)
		assertTrue(result.bytes.size <= 320 * 1024)
		val decoded = BitmapFactory.decodeByteArray(result.bytes, 0, result.bytes.size)
		assertTrue(kotlin.math.abs(decoded.height * 2 - decoded.width) <= 2)
		decoded.recycle()
	}

	@Test fun gifIsNeverFlattened() {
		val gif = Base64.decode("R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw==", Base64.DEFAULT)
		assertArrayEquals(gif, prepareCommunityImage(gif.inputStream()).bytes)
		assertTrue(runCatching { prepareCommunityImage(gif.copyOf(1000000).inputStream()) }.exceptionOrNull() is OversizedImage)
	}
}
