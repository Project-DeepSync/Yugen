package org.koitharu.kotatsu.home.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

class PosterLoadingRow(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val tile = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, 128f * density, 192f * density,
            0xff323542.toInt(), 0xff14151d.toInt(), Shader.TileMode.CLAMP)
    }
    private val pulse = ValueAnimator.ofFloat(.52f, .96f).apply {
        duration = 950
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { alpha = it.animatedValue as Float }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible && ValueAnimator.areAnimatorsEnabled()) {
            if (!pulse.isStarted) pulse.start()
        } else {
            pulse.cancel()
            alpha = 1f
        }
    }

    override fun onDetachedFromWindow() {
        pulse.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val save = canvas.save()
        if (layoutDirection == LAYOUT_DIRECTION_RTL) {
            canvas.translate(width.toFloat(), 0f)
            canvas.scale(-1f, 1f)
        }
        canvas.translate(16f * density, 0f)
        val getsu = org.koitharu.kotatsu.core.prefs.UiPackRuntime.angularCovers
        val radius = if (getsu) 0f else 18f * density
        val w = if (getsu) (width - 48f * density) / 3 else 128f * density
        repeat(if (getsu) 3 else (width / (138 * density)).toInt() + 1) {
            canvas.drawRoundRect(0f, 0f, w, if (getsu) w * 1.5f else 192f * density, radius, radius, tile)
            canvas.translate(w + 10f * density, 0f)
        }
        canvas.restoreToCount(save)
    }
}
