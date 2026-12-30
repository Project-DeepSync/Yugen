package org.koitharu.kotatsu.reader.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.main.ui.nav.rememberAnyDrawablePainter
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
	val c = MaterialTheme.colorScheme
	val accent = c.primary
	var dragging by remember(image) { mutableStateOf(false) }
	val guides by animateFloatAsState(if (dragging) 1f else 0f, label = "Crop guides")
	Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
		Surface(Modifier.fillMaxSize(), color = c.surface) {
			Column(Modifier.safeDrawingPadding().padding(horizontal = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
				Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(10.dp)) {
					FilledTonalIconButton(close) {
						Icon(rememberAnyDrawablePainter(R.drawable.ic_close), "Cancel", Modifier.size(21.dp))
					}
					Column(Modifier.weight(1f)) {
						Text("Section comments", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
						val chapter = page.target.chapterTitle.ifBlank { page.target.workTitle }
						Text("Page ${page.index + 1}  ·  $chapter", style = MaterialTheme.typography.bodySmall,
							color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
					}
					IconButton({ crop = initial }, enabled = crop != initial) {
						Icon(rememberAnyDrawablePainter(R.drawable.ic_restart), "Reset selection", Modifier.size(23.dp))
					}
				}
				Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
					Canvas(Modifier.aspectRatio(image.width.toFloat() / image.height).clip(RoundedCornerShape(18.dp)).pointerInput(image) {
						var horizontal = 0
						var vertical = 0
						detectDragGestures(onDragEnd = { dragging = false }, onDragCancel = { dragging = false }, onDragStart = { p ->
							dragging = true
							val x = p.x / size.width
							val y = p.y / size.height
							val reach = 24.dp.toPx()
							val grabX = minOf(reach, crop.width * size.width * .32f)
							val grabY = minOf(reach, crop.height * size.height * .32f)
							horizontal = when {
								abs(x - crop.left) * size.width < grabX -> -1
								abs(x - crop.right) * size.width < grabX -> 1
								else -> 0
							}
							vertical = when {
								abs(y - crop.top) * size.height < grabY -> -1
								abs(y - crop.bottom) * size.height < grabY -> 1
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
						drawRect(Color.Black.copy(alpha = .45f), r.topLeft, r.size, style = Stroke(3.dp.toPx()))
						drawRect(Color.White.copy(alpha = .9f), r.topLeft, r.size, style = Stroke(1.dp.toPx()))
						if (guides > 0f) for (i in 1..2) {
							val x = r.left + r.width * i / 3f
							val y = r.top + r.height * i / 3f
							val line = Color.White.copy(alpha = guides * .52f)
							drawLine(line, Offset(x,r.top), Offset(x,r.bottom), 1.dp.toPx())
							drawLine(line, Offset(r.left,y), Offset(r.right,y), 1.dp.toPx())
						}
						val arm = minOf(19.dp.toPx(), r.width / 4f, r.height / 4f)
						for (corner in listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight)) {
							val dx = if (corner.x == r.left) arm else -arm
							val dy = if (corner.y == r.top) arm else -arm
							for (outline in listOf(true, false)) {
								val ink = if (outline) Color.Black.copy(alpha = .62f) else accent
								val width = if (outline) 6.dp.toPx() else 4.dp.toPx()
								drawLine(ink, corner, corner + Offset(dx,0f), width, StrokeCap.Round)
								drawLine(ink, corner, corner + Offset(0f,dy), width, StrokeCap.Round)
							}
						}
					}
				}
				Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(7.dp)) {
					Icon(rememberAnyDrawablePainter(R.drawable.ic_crop), null, Modifier.size(16.dp), tint = c.onSurfaceVariant)
					Text(if (dragging) "${(crop.width * image.width).roundToInt()} × ${(crop.height * image.height).roundToInt()} px"
						else "Drag edges to resize or the centre to move", style = MaterialTheme.typography.bodySmall,
						color = c.onSurfaceVariant)
				}
				Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
					val shape = RoundedCornerShape(18.dp)
					val inset = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
					FilledTonalButton({ discuss(null) }, Modifier.weight(1f).heightIn(min = 52.dp), shape = shape, contentPadding = inset) {
						Icon(rememberAnyDrawablePainter(R.drawable.ic_novel_comments), null, Modifier.size(19.dp))
						Spacer(Modifier.width(8.dp))
						Text("Replies")
					}
					Button({
						val x = (crop.left * image.width).toInt()
						val y = (crop.top * image.height).toInt()
						discuss(Bitmap.createBitmap(image, x, y, (crop.right * image.width).toInt() - x,
							(crop.bottom * image.height).toInt() - y))
					}, Modifier.weight(1.18f).heightIn(min = 52.dp), shape = shape, contentPadding = inset) {
						Icon(rememberAnyDrawablePainter(R.drawable.ic_edit), null, Modifier.size(19.dp))
						Spacer(Modifier.width(8.dp))
						Text("Comment", fontWeight = FontWeight.SemiBold)
					}
				}
			}
		}
	}
}
