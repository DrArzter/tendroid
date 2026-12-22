package com.motandrwall.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.TextView
import com.motandrwall.app.R

enum class StatusKind(val color: Int) {
    OK(R.color.ok),
    BUSY(R.color.busy),
    NEW(R.color.accent_text),
    WARN(R.color.warn),
    ERR(R.color.err),
    OFF(R.color.text_3),
}

/** A drawn mark and its word. Each kind has its own shape, so colour is never the only sign. */
class StatusView(context: Context) : TextView(context) {
    init {
        visibility = GONE
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    fun show(kind: StatusKind, label: String) {
        val density = resources.displayMetrics.density
        val color = context.getColor(kind.color)
        text = label
        setTextColor(color)
        compoundDrawablePadding = (8 * density).toInt()
        setCompoundDrawablesRelativeWithIntrinsicBounds(StatusMark(kind, color, density), null, null, null)
        visibility = VISIBLE
    }
}

private class StatusMark(
    private val kind: StatusKind,
    color: Int,
    private val density: Float,
) : Drawable() {
    private val size = 9 * density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeWidth = 1.5f * density
    }

    override fun getIntrinsicWidth() = size.toInt()
    override fun getIntrinsicHeight() = size.toInt()

    override fun draw(canvas: Canvas) {
        val save = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        val middle = size / 2
        when (kind) {
            StatusKind.OK -> fill(canvas, 0f, 0f, size, 0f, size, size, 0f, size)
            StatusKind.WARN -> fill(canvas, middle, 0f, size, size, 0f, size)
            StatusKind.ERR -> fill(canvas, middle, 0f, size, middle, middle, size, 0f, middle)
            StatusKind.NEW -> {
                frame(canvas)
                val dot = 1.5f * density
                fill(canvas, middle - dot, middle - dot, middle + dot, middle - dot, middle + dot, middle + dot, middle - dot, middle + dot)
            }
            StatusKind.BUSY -> {
                frame(canvas)
                fill(canvas, 0f, middle, size, middle, size, size, 0f, size)
            }
            StatusKind.OFF -> {
                paint.pathEffect = DashPathEffect(floatArrayOf(2 * density, 1.5f * density), 0f)
                frame(canvas)
            }
        }
        canvas.restoreToCount(save)
    }

    private fun frame(canvas: Canvas) {
        val inset = paint.strokeWidth / 2
        paint.style = Paint.Style.STROKE
        canvas.drawRect(inset, inset, size - inset, size - inset, paint)
    }

    private fun fill(canvas: Canvas, vararg points: Float) {
        val path = Path().apply {
            moveTo(points[0], points[1])
            for (index in 2 until points.size step 2) lineTo(points[index], points[index + 1])
            close()
        }
        paint.style = Paint.Style.FILL
        canvas.drawPath(path, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
