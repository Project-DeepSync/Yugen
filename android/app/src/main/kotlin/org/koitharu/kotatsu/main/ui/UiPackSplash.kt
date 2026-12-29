package org.koitharu.kotatsu.main.ui

import android.animation.ValueAnimator
import org.koitharu.kotatsu.settings.splashIdentity
import org.koitharu.kotatsu.settings.SplashIdentity
import android.app.Activity
import android.content.Context
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import androidx.core.content.res.ResourcesCompat
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.StartupStyle
import org.koitharu.kotatsu.core.prefs.UiLook
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Cold-start screens drawn by hand on a Canvas with the Yugen mark and name: a terminal boot, a ring spinner,
 * and Getsu's lunar transit. Any touch skips. Yugen's default keeps its own splash.
 */
object UiPackSplash {

	fun show(activity: Activity, settings: AppSettings) {
		if (settings.isPerformanceMode || !settings.isStartupAnimation) return
		val identity = activity.splashIdentity()
		val getsu = identity.logo == R.mipmap.yugen_getsu ||
			settings.homeVisualTheme == org.koitharu.kotatsu.home.ui.model.HomeVisualTheme.GETSU
		val style = if (getsu) StartupStyle.DEFAULT else settings.startupStyle
		if (identity.custom != null || (!getsu && style == StartupStyle.DEFAULT)) {
			YugenSplashOverlay.show(activity, identity)
			return
		}
		val decor = activity.window.decorView as? ViewGroup ?: return
		val view = PackSplashView(activity, style, identity)
		decor.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
		view.start { (view.parent as? ViewGroup)?.removeView(view) }
	}
}

private fun ease(t: Float) = 1f - (1f - t).pow(3)
private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)

private class PackSplashView(context: Context, private val style: StartupStyle, private val identity: SplashIdentity) : View(context) {

	private val totalMs = when (style) { StartupStyle.TERMINAL -> 2700L; StartupStyle.RING -> 2300L; StartupStyle.DEFAULT -> 1650L }
	private var tMs = 0f
	private var fade = 1f
	private var animator: ValueAnimator? = null
	private val d = resources.displayMetrics.density
	private val p = Paint(Paint.ANTI_ALIAS_FLAG)
	private val mono: Typeface? = ResourcesCompat.getFont(context, R.font.pack_dejavu_sans_mono)
	private val sans: Typeface? = ResourcesCompat.getFont(context, R.font.pack_opensans_body)
	private val logo = identity.drawable(context)

	init {
		isClickable = true
		elevation = 1000f
	}

	fun start(onEnd: () -> Unit) {
		animator = ValueAnimator.ofFloat(0f, totalMs.toFloat()).apply {
			duration = totalMs
			interpolator = LinearInterpolator()
			addUpdateListener {
				tMs = it.animatedValue as Float
				invalidate()
			}
			addListener(object : android.animation.AnimatorListenerAdapter() {
				override fun onAnimationEnd(a: android.animation.Animator) { fadeOut(onEnd) }
			})
			start()
		}
		setOnClickListener { animator?.cancel() }
	}

	private fun fadeOut(onEnd: () -> Unit) {
		animate().alpha(0f).setDuration(350).withEndAction(onEnd).start()
	}

	override fun onTouchEvent(event: MotionEvent): Boolean {
		if (event.action == MotionEvent.ACTION_UP) animator?.cancel()
		return true
	}

	override fun onDraw(c: Canvas) {
		when (style) {
			StartupStyle.TERMINAL -> drawTerminal(c)
			StartupStyle.RING -> drawRingBoot(c)
			StartupStyle.DEFAULT -> drawGetsu(c)
		}
	}

	// ------------------------------------------------------------------ terminal boot

	private fun drawTerminal(c: Canvas) {
		val w = width.toFloat(); val h = height.toFloat(); val t = tMs / 1000f
		c.drawColor(Color.parseColor("#0D0E11"))
		val cx = w / 2f; val cy = h / 2f - 14 * d
		// logo: revealed top-down in 18 steps
		val lw = 132 * d; val lh = 118 * d
		val rev = (seg(t, .25f, 1.1f) * 18).toInt() / 18f
		c.save()
		c.clipRect(cx - lw / 2, cy - lh / 2 - 30 * d, cx + lw / 2, cy - lh / 2 - 30 * d + lh * rev)
		logo.setBounds((cx - lw / 2).toInt(), (cy - lh / 2 - 30 * d).toInt(), (cx + lw / 2).toInt(), (cy + lh / 2 - 30 * d).toInt())
		logo.alpha = 255
		logo.draw(c)
		c.restore()
		// wordmark typed one letter at a time
		val size = min(34 * d, width * .82f / identity.name.length.coerceAtLeast(1))
		p.typeface = mono; p.textSize = size; p.color = Color.WHITE
		val ls = size * 0.42f
		val cell = p.measureText("M") + ls
		val word = identity.name.uppercase()
		val letters = word.length
		val typed = (seg(t, 1.1f, 2.0f) * letters).toInt()
		val total = cell * letters - ls
		val x0 = cx - total / 2f
		val base = cy + lh / 2 + 10 * d
		for (i in 0 until typed) {
			val x = x0 + i * cell
			val ch = word[i].toString()
			c.drawText(ch, x + (p.measureText("M") - p.measureText(ch)) / 2f, base, p)
		}
		// cursor
		val blink = t < 1.1f || ((t * 1000 / 525).toInt() % 2 == 0)
		if (t > 1.05f && blink) {
			p.color = Color.WHITE
			val cxr = x0 + typed * cell
			c.drawRect(cxr, base - size * 0.74f, cxr + p.measureText("M") * 0.62f, base, p)
		}
		// boot log
		p.textSize = 12 * d; p.color = Color.argb(107, 255, 255, 255)
		val lines = arrayOf(0.15f to "Started ${identity.name}", 0.5f to "Mounted library folders", 0.85f to "Reached target Browse")
		var y = h - 24 * d - (lines.size - 1) * 21 * d
		for ((at, text) in lines) {
			if (t >= at) {
				p.color = Color.parseColor("#6EE7A0"); c.drawText("[  OK  ]", 28 * d, y, p)
				p.color = Color.argb(107, 255, 255, 255); c.drawText(" $text", 28 * d + p.measureText("[  OK  ]"), y, p)
			}
			y += 21 * d
		}
		if (t > 1f) {
			p.textSize = 11.5f * d; p.color = Color.argb(66, 255, 255, 255)
			val s = "press any key to skip"
			c.drawText(s, w - 24 * d - p.measureText(s), h - 24 * d, p)
		}
	}

	// ------------------------------------------------------------------ ring spinner

	private fun drawRingBoot(c: Canvas) {
		val w = width.toFloat(); val h = height.toFloat(); val t = tMs / 1000f
		c.drawColor(Color.parseColor("#0C0E11"))
		p.shader = RadialGradient(w / 2, h * .44f, min(w, h) * .6f, Color.argb(28, 125, 208, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
		c.drawRect(0f, 0f, w, h, p); p.shader = null
		val cx = w / 2f; val cy = h / 2f - 10 * d
		val lp = ease(seg(t, .15f, .8f))
		val lw = 132 * d; val lh = 118 * d
		c.save(); c.scale(.92f + .08f * lp, .92f + .08f * lp, cx, cy - 34 * d)
		logo.setBounds((cx - lw / 2).toInt(), (cy - lh / 2 - 34 * d).toInt(), (cx + lw / 2).toInt(), (cy + lh / 2 - 34 * d).toInt())
		logo.alpha = (255 * lp).toInt()
		logo.draw(c)
		c.restore()
		// wordmark rises letter by letter, the spinner turns under it
		val size = min(38 * d, width * .82f / identity.name.length.coerceAtLeast(1))
		p.typeface = sans; p.textSize = size; p.color = Color.WHITE
		val gap = size * .3f
		val word = identity.name.uppercase()
		val widths = word.map { p.measureText(it.toString()) }
		var x = cx - (widths.sum() + gap * (word.length - 1)) / 2f
		val base = cy + lh / 2 + 24 * d
		word.forEachIndexed { i, g ->
			val a = ease(seg(t, .6f + i * .1f, 1.15f + i * .1f))
			p.alpha = (255 * a).toInt()
			c.drawText(g.toString(), x, base + (1f - a) * 9 * d, p)
			x += widths[i] + gap
		}
		p.alpha = 255
		drawRing(c, cx, base + 48 * d, 17 * d, t, ease(seg(t, .9f, 1.3f)))
	}

	private fun drawRing(c: Canvas, cx: Float, cy: Float, r: Float, t: Float, alpha: Float) {
		val sw = r * .22f
		val rr = r - sw / 2
		val oval = RectF(cx - rr, cy - rr, cx + rr, cy + rr)
		val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = sw; strokeCap = Paint.Cap.ROUND; color = Color.WHITE; this.alpha = (255 * alpha).toInt() }
		val done = tMs > totalMs - 450
		if (done) { c.drawArc(oval, -90f, 360f, false, ring); return }
		val cyc = ((t - 1.1f).coerceAtLeast(0f) / 1.25f) % 1f
		val sweep = if (cyc < .5f) 22f + 200f * (cyc / .5f) else 222f - 200f * ((cyc - .5f) / .5f)
		c.drawArc(oval, -90f + cyc * 360f, sweep, false, ring)
	}

	// Getsu: an orbit resolves into a crescent as the wordmark rises.
    private val moonAccent = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
    private fun drawGetsu(c: Canvas) {
        val t = (tMs / totalMs).coerceIn(0f, 1f)
        val ink = if (org.koitharu.kotatsu.core.prefs.UiPackRuntime.amoled) Color.BLACK else Color.rgb(7, 7, 9)
        val cx = width * .5f
        val cy = height * .46f
        val r = min(52f * d, min(width, height) * .16f)
        c.drawColor(ink)
        val orbit = ease(seg(t, .01f, .78f))
        val phase = (1f - cos(Math.PI * seg(t, .1f, .74f)).toFloat()) * .5f
        val reveal = ease(seg(t, .44f, .91f))
        p.reset()
        p.isAntiAlias = true
        p.color = moonAccent
        p.alpha = (255 * ease(seg(t, 0f, .22f))).toInt()
        c.drawCircle(cx, cy, r * .75f, p)
        p.color = ink
        c.drawCircle(cx + r * (1.6f - 1.31f * phase), cy - r * .09f, r * .70f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = d * 1.25f
        p.color = moonAccent
        c.drawArc(cx-r, cy-r, cx+r, cy+r, -90f, orbit * 360f, false, p)
        val angle = Math.PI * (2 * orbit - .5)
        p.style = Paint.Style.FILL
        p.color = Color.WHITE
        c.drawCircle(cx + r * cos(angle).toFloat(), cy + r * sin(angle).toFloat(), d * 3f, p)
        p.typeface = mono
        p.textSize = 21 * d
        p.textAlign = Paint.Align.CENTER
        p.letterSpacing = .20f + .32f * (1f - reveal)
        p.alpha = (255 * reveal).toInt()
        c.drawText("GETSU", cx, cy + r + (40f + 14f * (1f - reveal)) * d, p)
    }
}
