package com.example.floatingclock

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

object WeatherClient {
    val CITIES = listOf(
        "Киев",
        "Харьков",
        "Одесса",
        "Днепр",
        "Запорожье",
        "Львов",
        "Винница",
        "Полтава",
        "Чернигов",
        "Сумы",
        "Черкассы",
        "Житомир",
        "Ровно",
        "Луцк",
        "Тернополь",
        "Ивано-Франковск",
        "Ужгород",
        "Николаев",
        "Херсон",
        "Кропивницкий",
        "Черновцы"
    )

    data class WeatherInfo(
        val city: String,
        val temperature: Double,
        val description: String,
        val icon: String
    )

    private val mainHandler = Handler(Looper.getMainLooper())

    fun fetch(city: String, callback: (Result<WeatherInfo>) -> Unit) {
        Thread {
            val result = runCatching { fetchBlocking(city) }
            mainHandler.post { callback(result) }
        }.start()
    }

    private fun fetchBlocking(city: String): WeatherInfo {
        val encodedCity = URLEncoder.encode(city, "UTF-8")
        val geocodingUrl =
            "https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=10&language=ru&format=json"
        val geocoding = JSONObject(download(geocodingUrl))
        val places = geocoding.optJSONArray("results")
            ?: throw IllegalStateException("Город не найден")

        var place: JSONObject? = null
        for (i in 0 until places.length()) {
            val item = places.optJSONObject(i) ?: continue
            if (item.optString("country_code") == "UA") {
                place = item
                break
            }
        }
        if (place == null && places.length() > 0) place = places.optJSONObject(0)
        val selectedPlace = place ?: throw IllegalStateException("Город не найден")

        val latitude = selectedPlace.getDouble("latitude")
        val longitude = selectedPlace.getDouble("longitude")
        val weatherUrl =
            "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude&current=temperature_2m,weather_code&temperature_unit=celsius&timezone=auto"
        val weatherJson = JSONObject(download(weatherUrl))
        val current = weatherJson.optJSONObject("current")
            ?: throw IllegalStateException("Нет текущих погодных данных")
        val temperature = current.optDouble("temperature_2m", Double.NaN)
        if (temperature.isNaN()) throw IllegalStateException("Нет температуры")
        val code = current.optInt("weather_code", -1)
        val condition = describe(code)

        return WeatherInfo(
            city = city,
            temperature = temperature,
            description = condition.first,
            icon = condition.second
        )
    }

    private fun download(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 10000
        connection.readTimeout = 10000
        connection.requestMethod = "GET"
        connection.setRequestProperty("Accept", "application/json")
        return try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Weather server error: $code")
            }
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun describe(code: Int): Pair<String, String> {
        return when (code) {
            0 -> "Ясно" to "☀️"
            1 -> "Преимущественно ясно" to "🌤️"
            2 -> "Переменная облачность" to "⛅"
            3 -> "Пасмурно" to "☁️"
            45, 48 -> "Туман" to "🌫️"
            51, 53, 55 -> "Морось" to "🌦️"
            56, 57 -> "Ледяная морось" to "🌧️"
            61, 63, 65 -> "Дождь" to "🌧️"
            66, 67 -> "Ледяной дождь" to "🌧️"
            71, 73, 75, 77 -> "Снег" to "❄️"
            80, 81, 82 -> "Ливень" to "🌧️"
            85, 86 -> "Снегопад" to "🌨️"
            95, 96, 99 -> "Гроза" to "⛈️"
            else -> "Нет описания" to "🌡️"
        }
    }

    fun formatTemperature(value: Double): String =
        String.format(Locale.US, "%+.1f°C", value)
}
