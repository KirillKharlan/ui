package com.example.floatingclock

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.widget.TextView
import kotlin.math.ceil

/** Текст с контуром и отдельным растяжением по высоте. */
class OutlineTextView(context: Context) : TextView(context) {
    private var fill = Color.BLACK
    private var outline = Color.WHITE
    private var stroke = 0f
    private var heightScale = 1f

    fun applyStyle() {
        val p = AppPrefs.prefs(context)
        val density = resources.displayMetrics.density
        fill = p.getInt(AppPrefs.TEXT_COLOR, Color.BLACK)
        outline = p.getInt("outline_color",
            if (Color.luminance(fill) > 0.5f) Color.BLACK else Color.WHITE)
        stroke = p.getInt("outline_width", 3) * density
        heightScale = p.getInt("height_scale", 100) / 100f
        textSize = p.getInt("text_size", 18).toFloat()
        textScaleX = p.getInt("width_scale", 100) / 100f
        val pad = ceil(stroke / 2).toInt()
        setPadding(pad, pad, pad, pad)
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        super.onMeasure(widthSpec, heightSpec)
        setMeasuredDimension(measuredWidth, ceil(measuredHeight * heightScale).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val textLayout = layout ?: return
        canvas.save()
        canvas.scale(1f, heightScale)
        canvas.translate(compoundPaddingLeft.toFloat(), paddingTop.toFloat())
        if (stroke > 0) {
            paint.style = Paint.Style.STROKE
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = stroke
            paint.color = outline
            textLayout.draw(canvas)
        }
        paint.style = Paint.Style.FILL
        paint.color = fill
        textLayout.draw(canvas)
        canvas.restore()
    }
}
