package com.example.floatingclock

import android.app.Activity
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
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
        val prefs = AppPrefs.prefs(this)
        fun saved() = prefs.getString("saved_cities", "").orEmpty().lines().filter { it.isNotBlank() }
        var values: List<String> = emptyList()
        var onlySaved = false
        val adapter = object : BaseAdapter() {
            override fun getCount() = values.size
            override fun getItem(position: Int) = values[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convert: View?, group: ViewGroup): View {
                val city = values[position]
                val row = LinearLayout(this@addCityPicker)
                row.gravity = android.view.Gravity.CENTER_VERTICAL
                row.addView(TextView(this@addCityPicker).apply {
                    text = city.substringBefore('|')
                    textSize = 16f
                    setPadding(8, 24, 8, 24)
                }, LinearLayout.LayoutParams(0, -2, 1f))
                // Звёздочка у правого края: сохранить или убрать город.
                row.addView(Button(this@addCityPicker, null, android.R.attr.borderlessButtonStyle).apply {
                    text = if (city in saved()) "★" else "☆"
                    textSize = 22f
                    isFocusable = false
                    setOnClickListener {
                        val items = saved()
                        val updated = if (city in items) items - city else items + city
                        prefs.edit().putString("saved_cities", updated.joinToString("\n")).apply()
                        if (onlySaved) values = updated
                        notifyDataSetChanged()
                    }
                })
                return row
            }
        }
        fun show(items: List<String>) {
            values = items
            adapter.notifyDataSetChanged()
        }
        show(WeatherClient.CITIES)
        val list = ListView(this).apply { this.adapter = adapter }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 8, 32, 0)
            addView(input)
            addView(LinearLayout(context).apply {
                addView(Button(context).apply {
                    text = "Все города"
                    setOnClickListener {
                        onlySaved = false
                        input.setText("")
                        show(WeatherClient.CITIES)
                    }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(Button(context).apply {
                    text = "★ Мои города"
                    setOnClickListener {
                        input.setText("")
                        onlySaved = true
                        show(saved())
                        status.text = if (saved().isEmpty()) "Пока пусто: нажми ☆ у города" else ""
                    }
                }, LinearLayout.LayoutParams(0, -2, 1f))
            })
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
                    show(if (onlySaved) saved() else WeatherClient.CITIES)
                    return
                }
                onlySaved = false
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
