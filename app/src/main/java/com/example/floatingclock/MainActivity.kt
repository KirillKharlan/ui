package com.example.floatingclock

import android.app.Activity
import android.content.Intent
import android.graphics.Color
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
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView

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
