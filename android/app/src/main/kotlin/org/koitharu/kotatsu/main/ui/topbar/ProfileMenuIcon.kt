package org.koitharu.kotatsu.main.ui.topbar

import android.graphics.*
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView

/** Shared by the XML toolbar and Compose headers. The current tab drives the avatar-to-dots transition. */
internal class ProfileMenuIcon(context: android.content.Context, private val ink: Int) : Drawable() {
	private val logo = requireNotNull(androidx.appcompat.content.res.AppCompatResources.getDrawable(
		context, org.koitharu.kotatsu.R.drawable.ic_yugen_logo_header,
	)).mutate().apply { setTint(ink); setBounds(-180,-180,180,180) }
	private val sliders = requireNotNull(androidx.appcompat.content.res.AppCompatResources.getDrawable(
		context, org.koitharu.kotatsu.R.drawable.ic_tune,
	)).mutate().apply {
		setTint(ink)
		setBounds(-220, -220, 220, 220)
	}
	private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
	private val circle = Path().apply { addCircle(0f, 0f, 300f, Path.Direction.CW) }
	private val area = RectF(-300f, -300f, 300f, 300f)
	private var source: Bitmap? = null
	var progress = 0f
		set(value) {
			if (field == value) return
			field = value
			invalidateSelf()
		}

	private var tune = 0f
	private var open = false
	private var animator: android.animation.ValueAnimator? = null

	fun setOpen(value: Boolean) {
		if (open == value) return
		open = value
		animator?.cancel()
		animator = android.animation.ValueAnimator.ofFloat(tune, if (value) 1f else 0f).apply {
			duration = 240
			interpolator = android.view.animation.PathInterpolator(.4f, 0f, .2f, 1f)
			addUpdateListener {
				tune = it.animatedValue as Float
				invalidateSelf()
			}
			start()
		}
	}

	fun setPhoto(bitmap: Bitmap?) {
		if (source === bitmap) return
		source = bitmap
		invalidateSelf()
	}

	override fun draw(canvas: Canvas) {
		val save = canvas.save()
		canvas.translate(bounds.exactCenterX(), bounds.exactCenterY())
		val scale = minOf(bounds.width(), bounds.height()) / 600f
		canvas.scale(scale, scale)
		canvas.clipPath(circle)
		if (progress == 0f) {
			paint.alpha = (255 * (1f - tune)).toInt()
			if (source != null) canvas.drawBitmap(requireNotNull(source), null, area, paint)
			else {
				logo.alpha = paint.alpha
				logo.draw(canvas)
			}
		}
		// A menu keeps its own shape throughout tab transitions.
		paint.color = ink
		paint.alpha = (255 * progress).toInt()
		val radius = 26f * progress
		canvas.rotate(-45f * (1f - progress) * (1f - tune))
		val separation = (100f - 10f * tune) * progress * progress
		for (row in -1..1) {
			val x = when (row) { -1 -> 73f; 0 -> -73f; else -> 0f } * tune
			canvas.drawCircle(x, row * separation, radius * (1f - tune), paint)
		}
		if (tune > 0f) {
			val size = .3f + .47f * tune
			canvas.scale(size, size)
			sliders.alpha = (255 * tune).toInt()
			sliders.draw(canvas)
		}
		canvas.restoreToCount(save)
	}

	override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
	override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter; invalidateSelf() }
	@Deprecated("Deprecated in Android")
	override fun getOpacity() = PixelFormat.TRANSLUCENT
}

@Composable
internal fun ProfileMenuImage(photo: Bitmap?, fraction: Float, open: Boolean, modifier: Modifier) {
	val ink = androidx.compose.material3.MaterialTheme.colorScheme.onSurface.toArgb()
	AndroidView(
		modifier = modifier,
		factory = { context -> ImageView(context).apply {
			contentDescription = "Quick preferences"
			scaleType = ImageView.ScaleType.FIT_XY
			setImageDrawable(ProfileMenuIcon(context, ink))
		} },
		update = { view ->
			(view.drawable as ProfileMenuIcon).apply {
				setPhoto(photo)
				progress = fraction
				setOpen(open)
			}
		},
	)
}
