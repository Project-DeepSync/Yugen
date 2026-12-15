package org.koitharu.kotatsu.main.ui

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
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
import org.koitharu.kotatsu.core.prefs.UiLook
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Cold-start screens of the UI packs. Each is drawn by hand on a Canvas (no frames, no extra assets beyond the logos):
 * Shinkai boots like a terminal, Yomi is the Windows-style ring spinner, Getsu cuts the Zangetsu mark into place.
 * Any touch skips. Yugen keeps its own splash.
 */
object UiPackSplash {

	fun show(activity: Activity, settings: AppSettings) {
		val look = settings.uiLook
		if (settings.isPerformanceMode || !settings.isStartupAnimation) return
		if (look == UiLook.YUGEN) {
			YugenSplashOverlay.show(activity)
			return
		}
		val decor = activity.window.decorView as? ViewGroup ?: return
		val view = PackSplashView(activity, look)
		decor.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
		view.start { (view.parent as? ViewGroup)?.removeView(view) }
	}
}

private fun ease(t: Float) = 1f - (1f - t).pow(3)
private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)

private class PackSplashView(context: Context, private val look: UiLook) : View(context) {

	private val totalMs = when (look) { UiLook.SHINKAI -> 2700L; UiLook.YOMI -> 2300L; else -> 2300L }
	private var tMs = 0f
	private var fade = 1f
	private var animator: ValueAnimator? = null
	private val d = resources.displayMetrics.density
	private val p = Paint(Paint.ANTI_ALIAS_FLAG)
	private val mono: Typeface? = ResourcesCompat.getFont(context, R.font.pack_dejavu_sans_mono)
	private val sans: Typeface? = ResourcesCompat.getFont(context, R.font.pack_opensans_body)
	private val logo by lazy {
		val res = if (look == UiLook.SHINKAI) R.drawable.pack_shinkai_logo else R.drawable.pack_yomi_logo
		BitmapFactory.decodeResource(resources, res)
	}

	init {
		isClickable = true
		elevation = 1000f
		// BlurMaskFilter (Getsu glow) needs a software layer
		if (look == UiLook.GETSU) setLayerType(LAYER_TYPE_SOFTWARE, null)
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
		when (look) {
			UiLook.SHINKAI -> drawShinkai(c)
			UiLook.YOMI -> drawYomi(c)
			else -> drawGetsu(c)
		}
	}

	// ------------------------------------------------------------------ Shinkai: terminal boot

	private fun drawShinkai(c: Canvas) {
		val w = width.toFloat(); val h = height.toFloat(); val t = tMs / 1000f
		c.drawColor(Color.parseColor("#0D0E11"))
		val cx = w / 2f; val cy = h / 2f - 14 * d
		// logo: revealed top-down in 18 steps
		val lw = 214 * d; val lh = lw * logo.height / logo.width
		val rev = (seg(t, .25f, 1.1f) * 18).toInt() / 18f
		c.save()
		c.clipRect(cx - lw / 2, cy - lh / 2 - 30 * d, cx + lw / 2, cy - lh / 2 - 30 * d + lh * rev)
		p.alpha = 255
		c.drawBitmap(logo, null, RectF(cx - lw / 2, cy - lh / 2 - 30 * d, cx + lw / 2, cy + lh / 2 - 30 * d), p)
		c.restore()
		// wordmark SH(torii)NKAI typed one letter at a time
		val size = 34 * d
		p.typeface = mono; p.textSize = size; p.color = Color.WHITE
		val ls = size * 0.42f
		val cell = p.measureText("M") + ls
		val letters = 7
		val typed = (seg(t, 1.1f, 2.0f) * letters).toInt()
		val total = cell * letters - ls
		val x0 = cx - total / 2f
		val base = cy + lh / 2 + 10 * d
		for (i in 0 until typed) {
			val x = x0 + i * cell
			if (i == 2) drawTorii(c, x, base, p.measureText("M"), size) else {
				val ch = "SHINKAI"[i].toString()
				val gw = p.measureText(ch)
				c.drawText(ch, x + (p.measureText("M") - gw) / 2f, base, p)
			}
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
		val lines = arrayOf(0.15f to "Started Shinkai", 0.5f to "Mounted library folders", 0.85f to "Reached target Browse")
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

	private fun drawTorii(c: Canvas, x: Float, base: Float, w: Float, size: Float) {
		val hh = size * 0.74f; val top = base - hh; val u = w / 12f; val v = hh / 16f
		val path = Path().apply {
			moveTo(x, top + 3.4f * v); quadTo(x + 6 * u, top + .2f * v, x + 12 * u, top + 3.4f * v)
			lineTo(x + 11.3f * u, top + 6.4f * v); quadTo(x + 6 * u, top + 4f * v, x + .7f * u, top + 6.4f * v); close()
		}
		c.drawPath(path, p)
		c.drawRect(x + 1.8f * u, top + 7.6f * v, x + 10.2f * u, top + 9.5f * v, p)
		c.drawRect(x + 5.1f * u, top + 5f * v, x + 6.9f * u, top + 7.8f * v, p)
		c.drawRect(x + 2.7f * u, top + 6f * v, x + 4.9f * u, base, p)
		c.drawRect(x + 7.1f * u, top + 6f * v, x + 9.3f * u, base, p)
	}

	// ------------------------------------------------------------------ Yomi: ring spinner

	private fun drawYomi(c: Canvas) {
		val w = width.toFloat(); val h = height.toFloat(); val t = tMs / 1000f
		c.drawColor(Color.parseColor("#0C0E11"))
		p.shader = RadialGradient(w / 2, h * .44f, min(w, h) * .6f, Color.argb(28, 125, 208, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
		c.drawRect(0f, 0f, w, h, p); p.shader = null
		val cx = w / 2f; val cy = h / 2f - 10 * d
		val lp = ease(seg(t, .15f, .8f))
		val lw = 208 * d; val lh = lw * logo.height / logo.width
		c.save(); c.scale(.92f + .08f * lp, .92f + .08f * lp, cx, cy - 34 * d)
		p.alpha = (255 * lp).toInt()
		c.drawBitmap(logo, null, RectF(cx - lw / 2, cy - lh / 2 - 34 * d, cx + lw / 2, cy + lh / 2 - 34 * d), p)
		c.restore(); p.alpha = 255
		// wordmark Y (ring) M I
		val size = 38 * d
		p.typeface = sans; p.textSize = size; p.color = Color.WHITE
		val gap = size * .46f
		val ringD = size * .9f
		val glyphs = listOf("Y", null, "M", "I")
		val widths = glyphs.map { if (it == null) ringD else p.measureText(it) }
		val total = widths.sum() + gap * 3
		var x = cx - total / 2f
		val base = cy + lh / 2 + 24 * d
		glyphs.forEachIndexed { i, g ->
			val a = ease(seg(t, .6f + i * .1f, 1.15f + i * .1f))
			p.alpha = (255 * a).toInt()
			val dy = (1f - a) * 9 * d
			if (g != null) c.drawText(g, x, base + dy, p) else drawRing(c, x + ringD / 2, base - ringD / 2 + dy, ringD / 2, t, a)
			x += widths[i] + gap
		}
		p.alpha = 255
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

	// ------------------------------------------------------------------ Getsu: the mark is cut into place

	private fun drawGetsu(c: Canvas) {
		val w = width.toFloat(); val h = height.toFloat(); val t = (tMs / totalMs).coerceIn(0f, 1f)
		c.drawColor(Color.parseColor("#0B0B0F"))
		val size = min(w, h) * .62f
		c.save()
		c.translate((w - size) / 2f, (h - size) / 2f - 24 * d)
		val s = size / ZangetsuMark.SIDE
		c.scale(s, s)
		val rad = Math.toRadians(ZangetsuMark.BLADE_ANGLE_DEG.toDouble()).toFloat()
		val ux = cos(rad); val uy = sin(rad)
		val energy = Color.parseColor("#F80C19")
		val fill = Paint(Paint.ANTI_ALIAS_FLAG)
		val cut = ease(seg(t, .05f, .55f)); val heat = 1f - ease(seg(t, .52f, .98f))
		if (cut > 0f) {
			c.save(); clipWake(c, cut, ZangetsuMark.BLADE_ANGLE_DEG)
			if (heat > .02f) {
				fill.color = Color.argb(((.35f + .5f * heat).coerceIn(0f, 1f) * 255).toInt(), 248, 12, 25)
				fill.maskFilter = BlurMaskFilter((8 + 26 * heat).coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
				c.drawPath(ZangetsuMark.crescent, fill); fill.maskFilter = null
			}
			fill.color = blend(Color.WHITE, energy, heat)
			c.drawPath(ZangetsuMark.crescent, fill)
			c.restore()
		}
		// the blade, thrown along its own axis with motion ghosts
		if (t < .6f) {
			val travel = (ease(seg(t, 0f, .55f)) - 1f) * 431f
			val fadeIn = (t / .10f + .15f).coerceIn(0f, 1f)
			for ((back, a) in listOf(101f to .10f, 64f to .18f, 34f to .30f, 0f to 1f)) {
				val dd = travel - back
				c.save(); c.translate(ux * dd, uy * dd)
				fill.color = Color.argb((a * fadeIn * 255).toInt(), 255, 255, 255)
				c.drawPath(ZangetsuMark.blade, fill); c.restore()
			}
		} else {
			fill.color = Color.WHITE; c.drawPath(ZangetsuMark.blade, fill)
		}
		// the red slash
		val sp = ease(seg(t, .28f, .66f))
		if (sp > 0f) {
			c.save(); clipWake(c, sp, ZangetsuMark.BLADE_ANGLE_DEG)
			val flare = 1f - ease(seg(t, .5f, 1f))
			if (flare > .02f) {
				fill.color = Color.argb(((.4f + .5f * flare).coerceIn(0f, 1f) * 255).toInt(), 248, 12, 25)
				fill.maskFilter = BlurMaskFilter(10 + 20 * flare, BlurMaskFilter.Blur.NORMAL)
				c.drawPath(ZangetsuMark.slash, fill); fill.maskFilter = null
			}
			fill.color = energy; c.drawPath(ZangetsuMark.slash, fill)
			c.restore()
		}
		c.restore()
		// wordmark
		val a = ease(seg(t, .55f, .9f))
		p.typeface = ResourcesCompat.getFont(context, R.font.pack_inter_bold)
		p.textSize = 26 * d; p.color = Color.argb((255 * a).toInt(), 255, 255, 255); p.letterSpacing = .18f
		val word = "GETSU"
		c.drawText(word, (w - p.measureText(word)) / 2f, h / 2f + size / 2f + 30 * d - (1f - a) * 8 * d, p)
		p.letterSpacing = 0f
	}

	private fun clipWake(c: Canvas, prog: Float, deg: Float) {
		c.translate(ZangetsuMark.SIDE / 2, ZangetsuMark.SIDE / 2)
		c.rotate(deg)
		val edge = -620f + 1240f * prog
		c.clipRect(-700f, -700f, edge, 700f)
		c.rotate(-deg)
		c.translate(-ZangetsuMark.SIDE / 2, -ZangetsuMark.SIDE / 2)
	}

	private fun blend(a: Int, b: Int, f: Float): Int {
		val r = Color.red(a) + ((Color.red(b) - Color.red(a)) * f).toInt()
		val g = Color.green(a) + ((Color.green(b) - Color.green(a)) * f).toInt()
		val bl = Color.blue(a) + ((Color.blue(b) - Color.blue(a)) * f).toInt()
		return Color.rgb(r, g, bl)
	}
}
