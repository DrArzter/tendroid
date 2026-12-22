package com.motandrwall.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable

/** The page ground: one faint dot every 16dp. */
internal class DottedGround(ground: Int, dot: Int, density: Float) : Drawable() {
    private val paint = Paint().apply {
        val step = (16 * density).toInt().coerceAtLeast(1)
        val tile = Bitmap.createBitmap(step, step, Bitmap.Config.ARGB_8888)
        Canvas(tile).apply {
            drawColor(ground)
            drawCircle(density, density, density, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dot })
        }
        shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    override fun draw(canvas: Canvas) = canvas.drawRect(bounds, paint)

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}
