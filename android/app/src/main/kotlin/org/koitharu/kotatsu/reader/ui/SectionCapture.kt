package org.koitharu.kotatsu.reader.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.koitharu.kotatsu.community.CommunityTarget
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class PageCapture(val target: CommunityTarget, val index: Int, val image: Bitmap)

@Composable
internal fun SectionCapture(page: PageCapture, close: () -> Unit, discuss: (Bitmap?) -> Unit) {
	val image = page.image
	val preview = remember(image) { image.asImageBitmap() }
	val initial = Rect(.08f, .24f, .92f, .76f)
	var crop by remember(image) { mutableStateOf(initial) }
	val accent = MaterialTheme.colorScheme.primary
	Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
		Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
			Column(Modifier.safeDrawingPadding().padding(horizontal = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
				Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
					TextButton(close) { Text("Cancel") }
					Text("Page ${page.index + 1}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
						textAlign = androidx.compose.ui.text.style.TextAlign.Center)
					TextButton({ crop = initial }) { Text("Reset") }
				}
				Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
					Canvas(Modifier.aspectRatio(image.width.toFloat() / image.height).pointerInput(image) {
						var horizontal = 0
						var vertical = 0
						detectDragGestures(onDragStart = { p ->
							val x = p.x / size.width
							val y = p.y / size.height
							val reach = 26.dp.toPx()
							horizontal = when {
								abs(x - crop.left) * size.width < reach -> -1
								abs(x - crop.right) * size.width < reach -> 1
								else -> 0
							}
							vertical = when {
								abs(y - crop.top) * size.height < reach -> -1
								abs(y - crop.bottom) * size.height < reach -> 1
								else -> 0
							}
						}) { change, amount ->
							change.consume()
							val dx = amount.x / size.width
							val dy = amount.y / size.height
							val r = crop
							crop = if (horizontal == 0 && vertical == 0) {
								r.translate(dx.coerceIn(-r.left, 1f-r.right), dy.coerceIn(-r.top, 1f-r.bottom))
							} else Rect(
								if (horizontal < 0) (r.left + dx).coerceIn(0f, (r.right - .12f).coerceAtLeast(0f)) else r.left,
								if (vertical < 0) (r.top + dy).coerceIn(0f, (r.bottom - .08f).coerceAtLeast(0f)) else r.top,
								if (horizontal > 0) (r.right + dx).coerceIn((r.left + .12f).coerceAtMost(1f), 1f) else r.right,
								if (vertical > 0) (r.bottom + dy).coerceIn((r.top + .08f).coerceAtMost(1f), 1f) else r.bottom,
							)
						}
					}) {
						drawImage(preview, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
						val r = Rect(crop.left * size.width, crop.top * size.height, crop.right * size.width, crop.bottom * size.height)
						val dim = Color.Black.copy(alpha = .62f)
						drawRect(dim, size = Size(size.width, r.top))
						drawRect(dim, Offset(0f,r.bottom), Size(size.width, size.height-r.bottom))
						drawRect(dim, Offset(0f,r.top), Size(r.left,r.height))
						drawRect(dim, r.topRight, Size(size.width-r.right,r.height))
						drawRect(Color.White, r.topLeft, r.size, style = Stroke(2.dp.toPx()))
						for (point in listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight)) {
							drawCircle(Color.White, 8.dp.toPx(), point)
							drawCircle(accent, 5.dp.toPx(), point)
						}
					}
				}
				Text("Drag the edges to crop or the center to move", style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 10.dp))
				Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
					OutlinedButton({ discuss(null) }, Modifier.weight(1f)) { Text("View replies") }
					Button({
						val x = (crop.left * image.width).toInt()
						val y = (crop.top * image.height).toInt()
						discuss(Bitmap.createBitmap(image, x, y, (crop.right * image.width).toInt() - x,
							(crop.bottom * image.height).toInt() - y))
					}, Modifier.weight(1f)) { Text("Comment") }
				}
			}
		}
	}
}
