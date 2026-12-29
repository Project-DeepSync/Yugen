package org.koitharu.kotatsu.core.ui.widgets

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import androidx.core.graphics.ColorUtils
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.DockFinish
import org.koitharu.kotatsu.core.prefs.UiPackRuntime
import org.koitharu.kotatsu.core.util.ext.getThemeColor

/**
 * The top controls (logo, search, downloads, settings) drawn exactly like the floating dock: the page behind,
 * blurred by the same amount, under the dock's own glass colour, with the dock's rim and highlight.
 * Draws nothing special on Android 11 and below, where the dock is a plain translucent surface too.
 */
internal class TopFrostDrawable(
	private val host: View,
	val circle: Boolean,
	val outlined: Boolean,
	private val radiusPx: Float,
) : Drawable() {

	private val node = if (Build.VERSION.SDK_INT >= 31) RenderNode("topFrost") else null
	private val tint = topControlTint(host.context, circle, outlined)
	private val clip = Path()
	private val hostPosition = IntArray(2)
	private val pagePosition = IntArray(2)
	private val density = host.resources.displayMetrics.density
	private val blurEffect = if (Build.VERSION.SDK_INT >= 31) RenderEffect.createBlurEffect(11f * density, 11f * density, Shader.TileMode.CLAMP) else null
	private var lastX = Int.MIN_VALUE
	private var lastY = Int.MIN_VALUE

	init {
		// Headers slide and scroll by moving their layer only, so the blur is redrawn when the position changes.
		val follow = ViewTreeObserver.OnPreDrawListener follow@{
			if (disabled || !host.isAttachedToWindow || host.background !== this || !host.isShown) return@follow true
			// While pages swap the blurred copy has to follow every frame, or it lags behind the new page
			if (android.os.SystemClock.uptimeMillis() < pumpUntil) invalidateSelf()
			host.getLocationInWindow(hostPosition)
			if (hostPosition[0] != lastX || hostPosition[1] != lastY) {
				lastX = hostPosition[0]
				lastY = hostPosition[1]
				invalidateSelf()
			}
			true
		}
		val scroll = ViewTreeObserver.OnScrollChangedListener { if (!disabled) invalidateSelf() }
		host.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
			override fun onViewAttachedToWindow(v: View) {
				v.viewTreeObserver.addOnPreDrawListener(follow)
				v.viewTreeObserver.addOnScrollChangedListener(scroll)
			}

			override fun onViewDetachedFromWindow(v: View) {
				v.viewTreeObserver.removeOnPreDrawListener(follow)
				v.viewTreeObserver.removeOnScrollChangedListener(scroll)
			}
		})
		if (host.isAttachedToWindow) {
			host.viewTreeObserver.addOnPreDrawListener(follow)
			host.viewTreeObserver.addOnScrollChangedListener(scroll)
		}
	}

	override fun draw(canvas: Canvas) {
		val w = bounds.width().toFloat()
		val h = bounds.height().toFloat()
		if (w < 1f || h < 1f) return
		val r = if (circle) minOf(w, h) / 2f else radiusPx.coerceAtMost(minOf(w, h) / 2f)
		val x = bounds.left.toFloat()
		val y = bounds.top.toFloat()
		clip.rewind()
		clip.addRoundRect(x, y, x + w, y + h, r, r, Path.Direction.CW)
		val save = canvas.save()
		canvas.clipPath(clip)
		// The header can sit inside the page it blurs (Home). The copy drawn into the blur skips this surface.
		if (!recording && !disabled) {
			try {
				drawPage(canvas, x, y, w, h)
			} catch (e: Exception) {
				failed(e)
			} catch (e: StackOverflowError) {
				failed(e)
			}
		}
		tint.setBounds(bounds)
		if (!circle) tint.cornerRadius = r
		tint.draw(canvas)
		canvas.restoreToCount(save)
	}

	/**
	 * What to blur. Never a view that contains this control: drawing an ancestor from inside the draw of its own
	 * child re-enters display lists that are still being recorded. Home's header sits inside the page, so it
	 * blurs the cover art behind it instead.
	 */
	private fun source(): View? {
		val root = host.rootView
		val page = root.findViewById<View>(R.id.container)
		if (page != null && !contains(page)) return page
		// Only draw a sibling of this header. Never re-enter a parent display list.
		var parent = host.parent
		while (parent is View && parent !== page) {
			if (parent.id == R.id.layout_content) {
				for (id in intArrayOf(R.id.edge_root, R.id.catalogueHost, R.id.metadataCompose, R.id.pager)) {
					val source = parent.findViewById<View>(id)
					if (source != null && source.isShown && source.height > 0 && !contains(source)) return source
				}
				return (parent.parent?.parent?.parent as? View)?.findViewById<View>(R.id.ambient_window)
					?.takeIf { it.isShown && !contains(it) }
			}
			parent = parent.parent
		}
		return null
	}

	private fun contains(view: View): Boolean {
		var parent = host.parent
		while (parent != null) {
			if (parent === view) return true
			parent = parent.parent
		}
		return false
	}

	private fun drawPage(canvas: Canvas, x: Float, y: Float, w: Float, h: Float) {
		if (Build.VERSION.SDK_INT < 31 || UiPackRuntime.performance || !canvas.isHardwareAccelerated) return
		val node = node ?: return
		val page = source() ?: return
		// Never copy a page that is not laid out, or one that Compose/Surface content may refuse to record
		if (!page.isLaidOut || page.width <= 0 || page.height <= 0 || !host.isAttachedToWindow) return
		host.getLocationInWindow(hostPosition)
		page.getLocationInWindow(pagePosition)
		// Never pull a filter or list item up into the header when it sits below the controls.
		if (pagePosition[1] >= hostPosition[1] + y + h || pagePosition[1] + page.height <= hostPosition[1] + y) return
		node.setPosition(0, 0, w.toInt(), h.toInt())
		node.setRenderEffect(blurEffect)
		val recordingCanvas = node.beginRecording()
		recording = true
		var drawn = false
		try {
			recordingCanvas.translate(pagePosition[0] - hostPosition[0] - x, pagePosition[1] - hostPosition[1] - y)
			if (page.id == R.id.edge_root) {
				// Sample only the full-bleed art, outgoing cover and shade. Replaying
				// the entire hierarchy can reuse stale child display lists.
				drawLayer(recordingCanvas, page.findViewById(R.id.image_edge))
				drawLayer(recordingCanvas, page.findViewById(R.id.edge_previous))
				drawLayer(recordingCanvas, page.findViewById(R.id.edge_shade))
			} else {
				page.draw(recordingCanvas)
			}
			drawn = true
		} catch (e: RuntimeException) {
			// A view that is mid-draw cannot be copied; show the plain glass this frame rather than crash.
			failed(e)
		} finally {
			recording = false
			try {
				node.endRecording()
			} catch (_: RuntimeException) {
				// Recording never started or already ended
			}
		}
		if (!drawn) return
		canvas.translate(x, y)
		canvas.drawRenderNode(node)
		canvas.translate(-x, -y)
	}

	private fun drawLayer(canvas: Canvas, layer: View) {
		if (layer.visibility != View.VISIBLE || layer.alpha <= 0f) return
		if (layer is android.widget.ImageView && layer.drawable == null) return
		val save = canvas.save()
		canvas.translate(layer.left.toFloat(), layer.top.toFloat())
		canvas.concat(layer.matrix)
		if (layer.alpha < 1f) canvas.saveLayerAlpha(null, (layer.alpha * 255f).toInt())
		layer.draw(canvas)
		canvas.restoreToCount(save)
	}

	/** Blur is cosmetic: after repeated failures fall back to plain glass for the rest of the session instead of crashing. */
	private fun failed(e: Throwable) {
		failures++
		if (failures >= MAX_FAILURES) disabled = true
		android.util.Log.w("TopFrost", "Blur copy failed (" + failures + ")", e)
	}

	override fun setAlpha(alpha: Int) = Unit
	override fun setColorFilter(colorFilter: ColorFilter?) = Unit

	@Deprecated("Deprecated in Java")
	override fun getOpacity() = PixelFormat.TRANSLUCENT

	companion object {
		@Volatile
		var recording = false

		@Volatile
		var disabled = false

		@Volatile
		var pumpUntil = 0L

		/** Redraw every top-control blur on each frame for the next [ms], e.g. while the page behind changes. */
		fun pump(ms: Long) {
			pumpUntil = maxOf(pumpUntil, android.os.SystemClock.uptimeMillis() + ms)
		}

		@Volatile
		var failures = 0
		const val MAX_FAILURES = 3

	}
}

/**
 * Background for a top control when the dock is frosted glass and the user wants the controls to match it,
 * otherwise null so the caller keeps its normal background.
 */
internal fun topControlGlass(host: View, circle: Boolean = false, outlined: Boolean = false): Drawable? {
	if (!UiPackRuntime.topFrostActive) return topControlTint(host.context, circle, outlined)
	// The blur is a nicety: if it kept failing this session, the caller falls back to plain accent glass
	if (TopFrostDrawable.disabled) return topControlTint(host.context, circle, outlined)
	// Re-applying a header (theme or config change) reuses the drawable instead of stacking listeners on the view
	(host.background as? TopFrostDrawable)?.let { if (it.circle == circle && it.outlined == outlined) return it }
	return TopFrostDrawable(host, circle, outlined, UiPackRuntime.radius * host.resources.displayMetrics.density)
}
