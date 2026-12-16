package org.koitharu.kotatsu.image.ui

import android.graphics.*
import android.graphics.drawable.ShapeDrawable
import android.os.Build
import android.view.View
import android.widget.ImageView
import androidx.core.view.doOnLayout

fun View.coverShade(stops: FloatArray, vararg opacity: Int) {
    background = ShapeDrawable(android.graphics.drawable.shapes.RectShape()).apply {
        shaderFactory = object : ShapeDrawable.ShaderFactory() {
            override fun resize(width: Int, height: Int): Shader = LinearGradient(
                0f, 0f, 0f, height.coerceAtLeast(1).toFloat(),
                opacity.map { it shl 24 }.toIntArray(), stops, Shader.TileMode.CLAMP
            )
        }
    }
}

fun ImageView.glass(radius: Float, saturation: Float = 1.35f, brightness: Float = 1f, edge: Boolean = false) {
    val matrix = ColorMatrix().apply {
        setSaturation(saturation)
        postConcat(ColorMatrix().apply { setScale(brightness, brightness, brightness, 1f) })
    }
    colorFilter = if (radius > 0f) ColorMatrixColorFilter(matrix) else null
    if (Build.VERSION.SDK_INT < 31) return
    if (radius == 0f) {
        setRenderEffect(null)
        return
    }
    val pixels = radius * resources.displayMetrics.density
    val blur = RenderEffect.createBlurEffect(pixels, pixels, Shader.TileMode.CLAMP)
    if (!edge) setRenderEffect(blur) else doOnLayout {
        val mask = LinearGradient(0f, height * .44f, 0f, height.toFloat(),
            intArrayOf(0, 0x59000000, 0xe6000000.toInt(), Color.BLACK),
            floatArrayOf(0f, .38f, .76f, 1f), Shader.TileMode.CLAMP)
        setRenderEffect(RenderEffect.createBlendModeEffect(blur,
            RenderEffect.createShaderEffect(mask), BlendMode.DST_IN))
    }
}
