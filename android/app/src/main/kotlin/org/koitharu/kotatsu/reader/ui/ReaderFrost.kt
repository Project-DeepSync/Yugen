package org.koitharu.kotatsu.reader.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.layout.positionInWindow
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.UiPackRuntime

/**
 * The reader's bar and quick settings surface: the page behind, blurred like the home dock, under a neutral
 * (never blue) tint. With frosted glass switched off in Plugins it is plain black with no outline.
 * Getsu has its own surfaces and does not use this.
 */
internal class ReaderFrost(private val host: View) {

	private val node = if (Build.VERSION.SDK_INT >= 31) RenderNode("readerFrost") else null
	private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val clip = Path()
	private val hostPosition = IntArray(2)
	private val pagePosition = IntArray(2)
	private var isRecording = false

	/** [x], [y] are relative to [host]. [panel] asks for a denser tint, so that settings text stays readable. */
	fun draw(canvas: Canvas, x: Float, y: Float, width: Float, height: Float, radius: Float, dark: Boolean, panel: Boolean) {
		if (width < 1f || height < 1f) return
		clip.rewind()
		clip.addRoundRect(x, y, x + width, y + height, radius, radius, Path.Direction.CW)
		val save = canvas.save()
		canvas.clipPath(clip)
		if (!UiPackRuntime.readerFrost) {
			canvas.drawColor(Color.BLACK)
			// Plain black would melt into a black reading theme, so the bar keeps a visible edge.
			// Doubled because the clip cuts the outer half of the stroke off.
			paint.style = Paint.Style.STROKE
			paint.strokeWidth = 2f * host.resources.displayMetrics.density
			paint.color = Color.argb(110, 255, 255, 255)
			canvas.drawPath(clip, paint)
		} else {
			val blurred = drawPage(canvas, x, y, width, height)
			val alpha = when {
				!blurred -> 235
				panel -> 215
				else -> 150
			}
			canvas.drawColor(if (dark) Color.argb(alpha, 18, 18, 18) else Color.argb(alpha, 246, 246, 246))
			paint.style = Paint.Style.STROKE
			paint.strokeWidth = host.resources.displayMetrics.density
			paint.color = if (dark) Color.argb(36, 255, 255, 255) else Color.argb(28, 0, 0, 0)
			canvas.drawPath(clip, paint)
		}
		canvas.restoreToCount(save)
	}

	private fun drawPage(canvas: Canvas, x: Float, y: Float, width: Float, height: Float): Boolean {
		if (Build.VERSION.SDK_INT < 31 || UiPackRuntime.performance || !canvas.isHardwareAccelerated) return false
		val node = node ?: return false
		// Re-entrant draw: the page being recorded contains this very surface (e.g. the bar preview in
		// settings, where R.id.container is the fragment container holding it). Recording again would
		// throw, so fall back to the plain tint.
		if (isRecording) return false
		val page = host.rootView.findViewById<View>(R.id.container) ?: return false
		if (page === host || page.isAncestorOf(host)) return false
		host.getLocationInWindow(hostPosition)
		page.getLocationInWindow(pagePosition)
		val blur = 14f * host.resources.displayMetrics.density
		node.setPosition(0, 0, width.toInt(), height.toInt())
		node.setRenderEffect(RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP))
		val recording = node.beginRecording()
		isRecording = true
		try {
			recording.drawColor(pageColor(page))
			recording.translate(pagePosition[0] - hostPosition[0] - x, pagePosition[1] - hostPosition[1] - y)
			page.draw(recording)
		} finally {
			isRecording = false
			node.endRecording()
		}
		canvas.translate(x, y)
		canvas.drawRenderNode(node)
		canvas.translate(-x, -y)
		return true
	}

	private fun View.isAncestorOf(other: View): Boolean {
		var parent = other.parent
		while (parent != null) {
			if (parent === this) return true
			parent = parent.parent
		}
		return false
	}

	/** The deepest solid background down the page's first children: in novels, the reading theme's paper. */
	private fun pageColor(page: View): Int {
		var view: View? = page
		var color = page.context.getThemeColor(android.R.attr.colorBackground, Color.BLACK)
		while (view != null) {
			(view.background as? ColorDrawable)?.color?.let { if (Color.alpha(it) == 255) color = it }
			view = (view as? ViewGroup)?.getChildAt(0)
		}
		return color
	}
}

/** The same surface as a View background, for the manga dock. */
internal class ReaderFrostDrawable(
	private val host: View,
	private val radius: Float,
	private val dark: Boolean,
	private val panel: Boolean = false,
) : Drawable() {

	private val frost = ReaderFrost(host)
	private val position = IntArray(2)
	private var lastX = Int.MIN_VALUE
	private var lastY = Int.MIN_VALUE

	init {
		// Sliding bars only move their layer, so the recorded blur has to be redrawn as the position changes
		val follow = ViewTreeObserver.OnPreDrawListener {
			host.getLocationInWindow(position)
			if (position[0] != lastX || position[1] != lastY) {
				lastX = position[0]
				lastY = position[1]
				invalidateSelf()
			}
			true
		}
		host.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
			override fun onViewAttachedToWindow(v: View) = v.viewTreeObserver.addOnPreDrawListener(follow)
			override fun onViewDetachedFromWindow(v: View) = v.viewTreeObserver.removeOnPreDrawListener(follow)
		})
		if (host.isAttachedToWindow) host.viewTreeObserver.addOnPreDrawListener(follow)
	}

	override fun draw(canvas: Canvas) = frost.draw(
		canvas, bounds.left.toFloat(), bounds.top.toFloat(), bounds.width().toFloat(), bounds.height().toFloat(),
		radius, dark, panel,
	)

	override fun setAlpha(alpha: Int) = Unit
	override fun setColorFilter(colorFilter: ColorFilter?) = Unit

	@Deprecated("Deprecated in Java")
	override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** The same surface behind Compose content: a plain View, drawn exactly as the manga dock draws it. */
@Composable
internal fun ReaderFrostLayer(radius: Dp, dark: Boolean, modifier: Modifier, panel: Boolean = false) {
	var position by remember { mutableStateOf(Offset.Zero) }
	AndroidView(
		modifier = modifier.onGloballyPositioned { position = it.positionInWindow() },
		factory = { context ->
			val radiusPx = radius.value * context.resources.displayMetrics.density
			View(context).also { view ->
				val glass = ReaderFrostDrawable(view, radiusPx, dark, panel)
				view.background = glass
				val listener = ViewTreeObserver.OnScrollChangedListener { glass.invalidateSelf() }
				view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
					override fun onViewAttachedToWindow(v: View) = v.viewTreeObserver.addOnScrollChangedListener(listener)
					override fun onViewDetachedFromWindow(v: View) = v.viewTreeObserver.removeOnScrollChangedListener(listener)
				})
			}
		},
		update = {
			position // read, so that the blur follows the panel while it slides in
			it.background?.invalidateSelf()
		},
	)
}

/** The same surface for the manga quick settings panel. */
@Composable
internal fun Modifier.readerFrost(radius: Dp, dark: Boolean, panel: Boolean = false): Modifier {
	val view = LocalView.current
	val frost = remember(view) { ReaderFrost(view) }
	var position by remember { mutableStateOf(Offset.Zero) }
	var frame by remember { mutableIntStateOf(0) }
	DisposableEffect(view) {
		// Redraw as the pages scroll underneath
		val listener = ViewTreeObserver.OnScrollChangedListener { frame++ }
		view.viewTreeObserver.addOnScrollChangedListener(listener)
		onDispose { view.viewTreeObserver.removeOnScrollChangedListener(listener) }
	}
	return onGloballyPositioned { position = it.positionInRoot() }
		.drawBehind {
			frame // read, so that a scroll draws this again
			drawIntoCanvas {
				frost.draw(it.nativeCanvas, position.x, position.y, size.width, size.height, radius.toPx(), dark, panel)
			}
		}
}
