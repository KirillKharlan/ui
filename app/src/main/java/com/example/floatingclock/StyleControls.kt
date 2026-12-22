package com.example.floatingclock

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.widget.*
import kotlin.math.*

private class ColorWheel(context: Context, initial: Int) : View(context) {
    private val hsv = FloatArray(3).also { Color.colorToHSV(initial, it) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val side = (260 * resources.displayMetrics.density).toInt()
    var onChange: (Int) -> Unit = {}
    val color get() = Color.HSVToColor(hsv)

    fun setBrightness(value: Float) {
        hsv[2] = value
        invalidate()
        onChange(color)
    }

    val brightness get() = hsv[2]

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(side, side)

    override fun onDraw(canvas: Canvas) {
        val c = width / 2f
        val r = min(width, height) / 2f - 12
        paint.style = Paint.Style.FILL
        paint.shader = SweepGradient(c, c, intArrayOf(Color.RED, Color.YELLOW, Color.GREEN,
            Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED), null)
        canvas.drawCircle(c, c, r, paint)
        paint.shader = RadialGradient(c, c, r, Color.WHITE, 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawCircle(c, c, r, paint)
        paint.shader = null
        val angle = Math.toRadians(hsv[0].toDouble())
        val x = c + (cos(angle) * hsv[1] * r).toFloat()
        val y = c + (sin(angle) * hsv[1] * r).toFloat()
        paint.color = color
        canvas.drawCircle(x, y, 18f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 5f
        paint.color = Color.GRAY
        canvas.drawCircle(x, y, 18f, paint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent.requestDisallowInterceptTouchEvent(true)
        val c = width / 2f
        val dx = e.x - c
        val dy = e.y - c
        hsv[0] = ((Math.toDegrees(atan2(dy, dx).toDouble()) + 360) % 360).toFloat()
        hsv[1] = min(1f, hypot(dx, dy) / (min(width, height) / 2f - 12))
        invalidate()
        onChange(color)
        return true
    }
}

private fun slider(parent: LinearLayout, title: String, from: Int, to: Int, value: Int,
                   white: Boolean, onChange: (Int) -> Unit) {
    val label = TextView(parent.context)
    if (white) label.setTextColor(Color.WHITE)
    label.text = "$title: $value"
    parent.addView(label)
    parent.addView(SeekBar(parent.context).apply {
        max = to - from
        progress = value - from
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, p: Int, fromUser: Boolean) {
                label.text = "$title: ${p + from}"
                onChange(p + from)
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
    })
}

private fun Activity.pickColor(title: String, key: String, default: Int) {
    val wheel = ColorWheel(this, AppPrefs.prefs(this).getInt(key, default))
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = android.view.Gravity.CENTER_HORIZONTAL
        setPadding(40, 20, 40, 0)
    }
    val preview = View(this)
    preview.setBackgroundColor(wheel.color)
    wheel.onChange = { preview.setBackgroundColor(it) }
    box.addView(wheel)
    box.addView(preview, LinearLayout.LayoutParams(-1, 60))
    slider(box, "Яркость", 0, 100, (wheel.brightness * 100).roundToInt(), false) {
        wheel.setBrightness(it / 100f)
    }
    AlertDialog.Builder(this).setTitle(title)
        .setView(ScrollView(this).apply { addView(box) })
        .setPositiveButton("Сохранить") { _, _ ->
            AppPrefs.prefs(this).edit().putInt(key, wheel.color).apply()
        }
        .setNegativeButton("Отмена", null)
        .show()
}

fun Activity.addStyleControls(parent: LinearLayout) {
    fun button(title: String, action: () -> Unit) = parent.addView(Button(this).apply {
        text = title
        setOnClickListener { action() }
    })
    button("Цвет текста (палитра)") { pickColor("Цвет текста", AppPrefs.TEXT_COLOR, Color.BLACK) }
    button("Цвет контура (палитра)") { pickColor("Цвет контура", "outline_color", Color.WHITE) }
    fun setting(title: String, key: String, from: Int, to: Int, default: Int) =
        slider(parent, title, from, to, AppPrefs.prefs(this).getInt(key, default), true) {
            AppPrefs.prefs(this).edit().putInt(key, it).apply()
        }
    setting("Размер символов", "text_size", 8, 60, 18)
    setting("Ширина символов, %", "width_scale", 50, 200, 100)
    setting("Высота символов, %", "height_scale", 50, 200, 100)
    setting("Толщина контура", "outline_width", 0, 10, 3)
}
