package com.example.floatingclock

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView

    private val paletteColors = listOf(
        "Белый" to Color.WHITE,
        "Жёлтый" to Color.YELLOW,
        "Зелёный" to Color.GREEN,
        "Бирюзовый" to Color.CYAN,
        "Синий" to Color.rgb(45, 130, 255),
        "Фиолетовый" to Color.rgb(180, 90, 255),
        "Красный" to Color.RED,
        "Оранжевый" to Color.rgb(255, 145, 40)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 40, 36, 40)
            setBackgroundColor(Color.rgb(16, 21, 28))
        }
        val scroll = ScrollView(this).apply { addView(content) }
        setContentView(scroll)

        fun text(value: String, size: Float, bold: Boolean = false) {
            content.addView(TextView(this).apply {
                text = value
                textSize = size
                setTextColor(Color.WHITE)
                if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, 14, 0, 14)
            })
        }
        fun button(value: String, action: () -> Unit) {
            content.addView(Button(this).apply {
                text = value
                isAllCaps = false
                setOnClickListener { action() }
            })
        }

        text("Плавающие часы", 26f, true)
        text("Выбери показатели для плавающей панели.", 14f)
        status = TextView(this).apply { setTextColor(Color.GREEN) }
        content.addView(status)
        button("Разрешение «Поверх других окон»") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")))
        }

        text("Показатели", 19f, true)
        toggle(content, "Часы с секундами", AppPrefs.CLOCK)
        toggle(content, "Дата и номер дня недели", AppPrefs.DATE)
        toggle(content, "Скорость интернета ↓ / ↑", AppPrefs.NETWORK)
        toggle(content, "Температура устройства (АКБ)", AppPrefs.TEMP)
        toggle(content, "FPS (если доступно)", AppPrefs.FPS)
        toggle(content, "Герцовка экрана (Hz)", AppPrefs.HZ)

        text("Погода", 19f, true)
        text("Выбери город. Геолокация не используется.", 14f)
        val cityOptions = listOf("Выбери город") + WeatherClient.CITIES
        val cityAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            cityOptions
        ).also {
            it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        val citySpinner = Spinner(this).apply {
            adapter = cityAdapter
            val savedCity = AppPrefs.prefs(this@MainActivity)
                .getString(AppPrefs.WEATHER_CITY, "").orEmpty()
            val index = cityOptions.indexOf(savedCity).let { if (it < 0) 0 else it }
            setSelection(index)
        }
        citySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedCity = if (position == 0) "" else cityOptions[position]
                AppPrefs.prefs(this@MainActivity).edit()
                    .putString(AppPrefs.WEATHER_CITY, selectedCity)
                    .apply()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        content.addView(citySpinner)
        toggle(content, "Температура воздуха", AppPrefs.AIR_TEMP)
        toggle(content, "Погодные условия", AppPrefs.WEATHER)
        text("Данные погоды: Open-Meteo. Обновление примерно раз в 30 минут.", 12f)

        text("Внешний вид панели", 19f, true)
        addAppearanceSettings(content)
        toggle(content, "Пропускать нажатия сквозь панель", AppPrefs.CLICK_THROUGH, false)
        text("Когда этот режим включён, нажатия проходят к приложению под панелью. Для перемещения панели выключи его.", 12f)

        text("Свой показатель", 19f, true)
        val custom = EditText(this).apply {
            hint = "Например: Режим Focus"
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setText(AppPrefs.prefs(this@MainActivity).getString("custom_text", ""))
        }
        content.addView(custom)
        toggle(content, "Показывать свой текст", AppPrefs.CUSTOM, false)
        button("Сохранить текст") {
            AppPrefs.prefs(this).edit().putString("custom_text", custom.text.toString()).apply()
        }
        button("Показать панель") { startOverlay() }
        button("Скрыть панель") { stopService(Intent(this, OverlayService::class.java)) }
        text("FPS сторонних игр может быть недоступен обычному приложению. Температура устройства берётся с датчика аккумулятора.", 12f)
        updateStatus()
    }

    private fun addAppearanceSettings(parent: LinearLayout) {
        val prefs = AppPrefs.prefs(this)

        val preview = TextView(this).apply {
            text = "19:23:22  •  21.12.2026 | 1  •  90 Hz"
            textSize = 16f
            setPadding(0, 8, 0, 8)
        }
        parent.addView(preview)

        val opacityLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
        }
        parent.addView(opacityLabel)

        val currentOpacity = prefs.getInt(AppPrefs.TEXT_OPACITY, 100).coerceIn(10, 100)
        val opacitySeek = SeekBar(this).apply {
            max = 90
            progress = currentOpacity - 10
        }
        parent.addView(opacitySeek)

        fun updatePreview() {
            val opacity = prefs.getInt(AppPrefs.TEXT_OPACITY, 100).coerceIn(10, 100)
            val color = prefs.getInt(AppPrefs.TEXT_COLOR, Color.WHITE)
            opacityLabel.text = "Прозрачность текста: $opacity%"
            preview.setTextColor(color)
            preview.alpha = opacity / 100f
        }
        opacitySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = (progress + 10).coerceIn(10, 100)
                prefs.edit().putInt(AppPrefs.TEXT_OPACITY, value).apply()
                updatePreview()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        val paletteTitle = TextView(this).apply {
            text = "Цвет текста"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, 14, 0, 8)
        }
        parent.addView(paletteTitle)

        val rows = listOf(paletteColors.take(4), paletteColors.drop(4))
        rows.forEach { rowColors ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 4, 0, 4)
            }
            rowColors.forEach { (name, color) ->
                val swatch = TextView(this).apply {
                    gravity = android.view.Gravity.CENTER
                    textSize = 18f
                    contentDescription = name
                    val size = dp(38)
                    layoutParams = LinearLayout.LayoutParams(size, size).apply {
                        marginEnd = dp(14)
                    }
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(color)
                        val selected = prefs.getInt(AppPrefs.TEXT_COLOR, Color.WHITE) == color
                        setStroke(dp(if (selected) 3 else 1), if (selected) Color.WHITE else Color.GRAY)
                    }
                    if (prefs.getInt(AppPrefs.TEXT_COLOR, Color.WHITE) == color) {
                        text = "✓"
                        setTextColor(if (color == Color.YELLOW || color == Color.CYAN || color == Color.WHITE) Color.BLACK else Color.WHITE)
                    }
                    setOnClickListener {
                        prefs.edit().putInt(AppPrefs.TEXT_COLOR, color).apply()
                        addAppearanceSettingsRefresh(parent, preview, opacityLabel)
                        // Rebuild the palette so the selection ring moves to the new color.
                        val index = parent.indexOfChild(paletteTitle)
                        if (index >= 0) {
                            // The palette rows immediately follow the palette title.
                            while (parent.childCount > index + 1) parent.removeViewAt(index + 1)
                            addPaletteRows(parent, paletteTitle, preview, opacityLabel)
                        }
                    }
                }
                row.addView(swatch)
            }
            parent.addView(row)
        }

        updatePreview()
    }

    private fun addAppearanceSettingsRefresh(parent: LinearLayout, preview: TextView, opacityLabel: TextView) {
        val prefs = AppPrefs.prefs(this)
        preview.setTextColor(prefs.getInt(AppPrefs.TEXT_COLOR, Color.WHITE))
        val opacity = prefs.getInt(AppPrefs.TEXT_OPACITY, 100).coerceIn(10, 100)
        opacityLabel.text = "Прозрачность текста: $opacity%"
        preview.alpha = opacity / 100f
    }

    private fun addPaletteRows(parent: LinearLayout, paletteTitle: TextView, preview: TextView, opacityLabel: TextView) {
        val prefs = AppPrefs.prefs(this)
        paletteColors.chunked(4).forEach { rowColors ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 4, 0, 4)
            }
            rowColors.forEach { (name, color) ->
                val swatch = TextView(this).apply {
                    gravity = android.view.Gravity.CENTER
                    textSize = 18f
                    contentDescription = name
                    layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply {
                        marginEnd = dp(14)
                    }
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(color)
                        val selected = prefs.getInt(AppPrefs.TEXT_COLOR, Color.WHITE) == color
                        setStroke(dp(if (selected) 3 else 1), if (selected) Color.WHITE else Color.GRAY)
                    }
                    if (prefs.getInt(AppPrefs.TEXT_COLOR, Color.WHITE) == color) {
                        text = "✓"
                        setTextColor(if (color == Color.YELLOW || color == Color.CYAN || color == Color.WHITE) Color.BLACK else Color.WHITE)
                    }
                    setOnClickListener {
                        prefs.edit().putInt(AppPrefs.TEXT_COLOR, color).apply()
                        addAppearanceSettingsRefresh(parent, preview, opacityLabel)
                        val index = parent.indexOfChild(paletteTitle)
                        if (index >= 0) {
                            while (parent.childCount > index + 1) parent.removeViewAt(index + 1)
                            addPaletteRows(parent, paletteTitle, preview, opacityLabel)
                        }
                    }
                }
                row.addView(swatch)
            }
            parent.addView(row)
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun toggle(parent: LinearLayout, title: String, key: String, default: Boolean = true) {
        parent.addView(Switch(this).apply {
            text = title
            setTextColor(Color.WHITE)
            isChecked = AppPrefs.enabled(this@MainActivity, key, default)
            setOnCheckedChangeListener { _, value ->
                AppPrefs.prefs(this@MainActivity).edit().putBoolean(key, value).apply()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) updateStatus()
    }

    private fun updateStatus() {
        status.text = if (Settings.canDrawOverlays(this))
            "Разрешение выдано" else "Нужно разрешение на показ поверх других окон"
    }

    private fun startOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")))
            return
        }
        val intent = Intent(this, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
    }
}
