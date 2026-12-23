package org.koitharu.kotatsu.main.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.RectF
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import androidx.core.view.doOnPreDraw
import androidx.fragment.app.Fragment
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.explore.ui.ExploreFragment
import org.koitharu.kotatsu.home.ui.HomeFragment

/** Only the small control rows travel above the changing app bar. Page artwork stays on the GPU. */
internal class TabHeaderMotion {
	private var running: ValueAnimator? = null
	private var generation = 0

	fun prepare(current: Fragment?, direction: Int): ((Fragment) -> Unit)? {
		val token = ++generation
		// The glass behind the controls must track the page change from its first frame, not catch up after it
		org.koitharu.kotatsu.core.ui.widgets.TopFrostDrawable.pump(750L)
		running?.cancel()
		if (direction == 0) return null
		val page = current?.view ?: return null
		val container = page.parent as? ViewGroup ?: return null
		val host = container.parent as? ViewGroup ?: return null
		val oldTop = container.top
		val before = try {
			capture(host, current)
		} catch (_: RuntimeException) {
			null
		} catch (_: OutOfMemoryError) {
			null
		}
		return { incoming ->
			host.doOnPreDraw {
				if (generation != token || incoming.isHidden || !incoming.isAdded) return@doOnPreDraw
				// Keep the outgoing list at its original window position when the shared bar changes height.
				if (current.isHidden && page.parent === container) {
					page.translationY = (oldTop - container.top).toFloat()
				}
				val after = try {
					capture(host, incoming)
				} catch (_: RuntimeException) {
					null
				} catch (_: OutOfMemoryError) {
					null
				} ?: return@doOnPreDraw
				if (before == null) return@doOnPreDraw
				val appBar = host.findViewById<View>(R.id.appbar) ?: return@doOnPreDraw
				val revealBar = appBar.isShown && container.top > oldTop
				if (revealBar) {
					appBar.alpha = 0f
				}
				val layer = try {
					HeaderLayer(host, before, after, direction)
				} catch (_: RuntimeException) {
					return@doOnPreDraw
				}
				layer.layout(0, 0, host.width, host.height)
				// Keep the moving controls inside the same status-bar blur as the incoming content.
				val overlay = if (incoming is ExploreFragment && container.top == 0 && container.left == 0)
					container.overlay else host.overlay
				overlay.add(layer)
				before.row.alpha = 0f
				after.row.alpha = 0f
				running = ValueAnimator.ofFloat(0f, 1f).apply {
					duration = 365L
					interpolator = PathInterpolator(.26f, 0f, .14f, 1f)
					addUpdateListener {
						if (revealBar) appBar.alpha = (it.animatedFraction * 1.25f).coerceAtMost(1f)
						layer.progress = it.animatedFraction
						layer.invalidate()
					}
					addListener(object : AnimatorListenerAdapter() {
						override fun onAnimationEnd(animation: Animator) {
							if (revealBar) {
								appBar.alpha = 1f
							}
							overlay.remove(layer)
							before.row.alpha = 1f
							after.row.alpha = 1f
							running = null
						}
					})
					start()
				}
			}
		}
	}

	private class Frame(
		val row: View, val image: Bitmap, val x: Int, val y: Int, val actions: Rect,
		val icons: List<Int>, val brandEnd: Int,
	)

	private fun capture(host: ViewGroup, fragment: Fragment): Frame? {
		val row: View = when (fragment) {
			is HomeFragment -> fragment.view?.findViewById(R.id.header_row)
			is ExploreFragment -> fragment.view?.findViewById(R.id.exploreHeader)
			else -> host.findViewById(R.id.layout_search)
		} ?: return null
		if (!row.isShown || row.width <= 0 || row.height <= 0 || row.layoutDirection == View.LAYOUT_DIRECTION_RTL) return null
		val position = Rect(0, 0, row.width, row.height)
		host.offsetDescendantRectToMyCoords(row, position)
		if (position.top < 0 || position.bottom > host.height) return null
		val bounds: Rect
		val count: Int
		if (fragment is ExploreFragment) {
			bounds = Rect(fragment.actionBounds)
			count = if (bounds.width() > 114 * row.resources.displayMetrics.density) 3 else 2
		} else {
			val group = row.findViewById<ViewGroup>(if (fragment is HomeFragment) R.id.header_actions else R.id.library_actions) ?: return null
			bounds = Rect(0, 0, group.width, group.height)
			(row as ViewGroup).offsetDescendantRectToMyCoords(group, bounds)
			count = (0 until group.childCount).count { group.getChildAt(it).visibility == View.VISIBLE }
		}
		if (bounds.isEmpty || bounds.left <= 0 || bounds.right > row.width || count !in 2..3) return null
		// First to last, as on screen
		val icons = when (fragment) {
			is HomeFragment -> listOf(R.drawable.ic_search, R.drawable.ic_notification, R.drawable.ic_settings)
			is ExploreFragment -> listOfNotNull(
				R.drawable.ic_search, R.drawable.ic_filter_funnel.takeIf { count == 3 }, R.drawable.ic_settings,
			)
			else -> listOfNotNull(R.drawable.ic_search, R.drawable.ic_download.takeIf { count == 3 }, R.drawable.ic_settings)
		}
		val image = Bitmap.createBitmap(row.width, row.height, Bitmap.Config.ARGB_8888)
		try {
			row.draw(Canvas(image))
		} catch (_: IllegalArgumentException) {
			// A plugin can supply a hardware-only icon. Fall back to the page transition.
			return null
		}
		val brand = when (fragment) {
			is HomeFragment -> row.findViewById<View>(R.id.header_brand)
			is ExploreFragment -> null
			else -> row.findViewById<View>(R.id.library_brand)
		}
		return Frame(row, image, position.left, position.top, bounds, icons, brand?.right ?: (fragment as? ExploreFragment)?.brandBounds?.right ?: 0)
	}

	/**
	 * The two rows cross-fade with their action pills cut out; the pill and its icons are drawn here as one
	 * shape that changes width, so it cannot split however many actions each tab has.
	 */
	private class HeaderLayer(host: ViewGroup, val from: Frame, val to: Frame, direction: Int) : View(host.context) {
		var progress = 0f
		private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
		private val src = Rect()
		private val dst = RectF()
		private val density = resources.displayMetrics.density
		private val sharedBrand = from.brandEnd > 0 && to.brandEnd > 0
		private val travel = direction * 18f * density
		private fun mix(a: Int, b: Int) = a + (b - a) * progress

		private val getsu = org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularNavigation
		private val dark = ColorUtils.calculateLuminance(
			context.getThemeColor(com.google.android.material.R.attr.colorSurface),
		) < .5
		// The real header icons are the accent colour in every theme. This used to draw them white (dark) or the
		// text colour (light) for the length of a tab switch, which read as a white flash in the top buttons.
		private val tint = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
		private val pill: Drawable = (if (!getsu && (dark || org.koitharu.kotatsu.core.prefs.UiPackRuntime.topFrostActive)) org.koitharu.kotatsu.core.ui.widgets.topControlTint(context) else null)
			?: GradientDrawable().apply {
				setColor(context.getThemeColor(com.google.android.material.R.attr.colorSurfaceContainer))
				cornerRadius = (if (getsu) 4 else 24) * density
				setStroke(density.toInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(tint, 48))
			}
		private val icons = (from.icons + to.icons).distinct().associateWith {
			ContextCompat.getDrawable(context, it)!!.mutate().apply { setTint(tint) }
		}

		override fun onDraw(canvas: Canvas) {
			drawRow(canvas, from, 1f - progress, -progress)
			drawRow(canvas, to, progress, 1f - progress)
			drawActions(canvas)
		}

		private fun drawRow(canvas: Canvas, frame: Frame, weight: Float, offset: Float) {
			val top = mix(from.y + from.actions.top, to.y + to.actions.top)
			val bottom = mix(from.y + from.actions.bottom, to.y + to.actions.bottom)
			val left = frame.x + travel * offset
			val y = (top + bottom - frame.image.height) / 2f
			val save = canvas.save()
			canvas.translate(left, y)
			canvas.clipOutRect(frame.actions)
			// The logo is shared by Home and library tabs. Move a single copy between their centres.
			val start = if (sharedBrand) frame.brandEnd else 0
			paint.alpha = (255 * weight).toInt()
			src.set(start, 0, frame.image.width, frame.image.height)
			dst.set(start.toFloat(), 0f, frame.image.width.toFloat(), frame.image.height.toFloat())
			canvas.drawBitmap(frame.image, src, dst, paint)
			canvas.restoreToCount(save)
			if (sharedBrand && frame === to) {
				paint.alpha = 255
				val end = mix(from.x + from.brandEnd, to.x + to.brandEnd)
				src.set(0, 0, frame.brandEnd, frame.image.height)
				dst.set(end - frame.brandEnd, y, end, y + frame.image.height)
				canvas.drawBitmap(frame.image, src, dst, paint)
			}
		}

		private fun centre(frame: Frame, index: Int): Float {
			val inset = 5f * density
			val slot = (frame.actions.width() - inset * 2) / frame.icons.size
			return frame.x + frame.actions.left + inset + slot * (index + .5f)
		}

		private fun drawActions(canvas: Canvas) {
			val top = mix(from.y + from.actions.top, to.y + to.actions.top)
			val bottom = mix(from.y + from.actions.bottom, to.y + to.actions.bottom)
			val left = mix(from.x + from.actions.left, to.x + to.actions.left)
			val right = mix(from.x + from.actions.right, to.x + to.actions.right)
			pill.setBounds(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
			pill.draw(canvas)
			val cy = (top + bottom) / 2f
			fun icon(res: Int, cx: Float, weight: Float) {
				val drawable = icons.getValue(res)
				val half = 10.5f * density
				drawable.alpha = (255 * weight).toInt().coerceIn(0, 255)
				drawable.setBounds((cx - half).toInt(), (cy - half).toInt(), (cx + half).toInt(), (cy + half).toInt())
				drawable.draw(canvas)
			}
			fun x(a: Float, b: Float) = a + (b - a) * progress
			// Search leads on every tab
			icon(to.icons.first(), x(centre(from, 0), centre(to, 0)), 1f)
			val lastFrom = from.icons.last()
			val lastTo = to.icons.last()
			val last = x(centre(from, from.icons.lastIndex), centre(to, to.icons.lastIndex))
			if (lastFrom == lastTo) {
				icon(lastTo, last, 1f)
			} else {
				icon(lastFrom, last, 1f - progress)
				icon(lastTo, last, progress)
			}
			val middleFrom = from.icons.getOrNull(1).takeIf { from.icons.size == 3 }
			val middleTo = to.icons.getOrNull(1).takeIf { to.icons.size == 3 }
			val middle = (left + right) / 2f
			if (middleFrom == middleTo) {
				middleTo?.let { icon(it, middle, 1f) }
			} else {
				middleFrom?.let { icon(it, middle, 1f - progress) }
				middleTo?.let { icon(it, middle, progress) }
			}
		}
	}
}
