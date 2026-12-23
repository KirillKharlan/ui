package com.example.floatingclock

import android.app.Activity
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.widget.*

/** Выбор города: готовый список или поиск по названию. */
fun Activity.addCityPicker(parent: LinearLayout) {
    fun label(value: String) =
        "Город: " + value.substringBefore('|').ifBlank { "не выбран" }
    val button = Button(this)
    button.text = label(AppPrefs.prefs(this).getString(AppPrefs.WEATHER_CITY, "").orEmpty())
    parent.addView(button)

    button.setOnClickListener {
        val input = EditText(this).apply {
            hint = "Название города"
            setSingleLine()
        }
        val status = TextView(this)
        val adapter = ArrayAdapter<String>(this, android.R.layout.simple_list_item_1)
        var values: List<String> = emptyList()
        fun show(items: List<String>) {
            values = items
            adapter.clear()
            adapter.addAll(items.map { it.substringBefore('|') })
        }
        show(WeatherClient.CITIES)
        val list = ListView(this).apply { this.adapter = adapter }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 8, 32, 0)
            addView(input)
            addView(status)
            addView(list)
        }
        val dialog = AlertDialog.Builder(this).setTitle("Выбор города")
            .setView(box).setNegativeButton("Отмена", null).show()
        list.setOnItemClickListener { _, _, position, _ ->
            val city = values[position]
            AppPrefs.prefs(this).edit().putString(AppPrefs.WEATHER_CITY, city).apply()
            button.text = label(city)
            dialog.dismiss()
        }

        val handler = Handler(Looper.getMainLooper())
        var search = Runnable {}
        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(text: Editable) {
                handler.removeCallbacks(search)
                val query = text.toString().trim()
                if (query.length < 2) {
                    status.text = ""
                    show(WeatherClient.CITIES)
                    return
                }
                status.text = "Поиск…"
                show(emptyList())
                // Ждём паузу в наборе, чтобы не слать запрос на каждую букву.
                search = Runnable {
                    WeatherClient.search(query) { result ->
                        if (input.text.toString().trim() != query) return@search
                        val found = result.getOrNull()
                        status.text = when {
                            found == null -> "Нет связи с сервером"
                            found.isEmpty() -> "Ничего не найдено"
                            else -> ""
                        }
                        show(found.orEmpty())
                    }
                }
                handler.postDelayed(search, 500)
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        })
    }
}
