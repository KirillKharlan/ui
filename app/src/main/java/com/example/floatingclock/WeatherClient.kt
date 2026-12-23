package com.example.floatingclock

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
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

    private val COORDINATES = listOf(
        50.4501 to 30.5234, 49.9935 to 36.2304, 46.4825 to 30.7233, 48.4647 to 35.0462,
        47.8388 to 35.1396, 49.8397 to 24.0297, 49.2331 to 28.4682, 49.5883 to 34.5514,
        51.4982 to 31.2893, 50.9077 to 34.7981, 49.4444 to 32.0598, 50.2547 to 28.6587,
        50.6199 to 26.2516, 50.7472 to 25.3254, 49.5535 to 25.5948, 48.9226 to 24.7111,
        48.6208 to 22.2879, 46.9750 to 31.9946, 46.6354 to 32.6169, 48.5079 to 32.2623,
        48.2921 to 25.9358
    )

    private fun fetchBlocking(city: String): WeatherInfo {
        // Найденный поиском город хранится как "название|широта|долгота".
        val parts = city.split('|')
        val (lat, lon) = if (parts.size == 3) {
            parts[1].toDouble() to parts[2].toDouble()
        } else {
            COORDINATES.getOrNull(CITIES.indexOf(city))
                ?: throw IllegalStateException("Город не найден")
        }
        // Если первый источник не ответил, пробуем второй.
        val (temperature, code) = runCatching { openMeteo(lat, lon) }
            .getOrElse { metNorway(lat, lon) }
        val condition = describe(code)
        return WeatherInfo(city, temperature, condition.first, condition.second)
    }

    private fun openMeteo(lat: Double, lon: Double): Pair<Double, Int> {
        val json = JSONObject(download(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code"
        ))
        val current = json.getJSONObject("current")
        return current.getDouble("temperature_2m") to current.optInt("weather_code", -1)
    }

    private fun metNorway(lat: Double, lon: Double): Pair<Double, Int> {
        val json = JSONObject(download(
            "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=$lat&lon=$lon"
        ))
        val data = json.getJSONObject("properties").getJSONArray("timeseries")
            .getJSONObject(0).getJSONObject("data")
        val temperature = data.getJSONObject("instant").getJSONObject("details")
            .getDouble("air_temperature")
        val symbol = data.optJSONObject("next_1_hours")?.optJSONObject("summary")
            ?.optString("symbol_code").orEmpty()
        val code = when {
            "thunder" in symbol -> 95
            "snow" in symbol -> 71
            "sleet" in symbol -> 66
            "rain" in symbol -> 61
            "fog" in symbol -> 45
            symbol.startsWith("clearsky") -> 0
            symbol.startsWith("fair") -> 1
            symbol.startsWith("partlycloudy") -> 2
            symbol.startsWith("cloudy") -> 3
            else -> -1
        }
        return temperature to code
    }

    fun search(query: String, callback: (Result<List<String>>) -> Unit) {
        Thread {
            val result = runCatching {
                val name = java.net.URLEncoder.encode(query, "UTF-8")
                val found = JSONObject(download(
                    "https://geocoding-api.open-meteo.com/v1/search?name=$name&count=20&language=ru"
                )).optJSONArray("results")
                (0 until (found?.length() ?: 0)).map { index ->
                    val item = found!!.getJSONObject(index)
                    val title = listOf("name", "admin1", "country")
                        .map { item.optString(it) }.filter { it.isNotBlank() }
                        .distinct().joinToString(", ").replace('|', ' ')
                    "$title|${item.getDouble("latitude")}|${item.getDouble("longitude")}"
                }
            }
            mainHandler.post { callback(result) }
        }.start()
    }

    private fun download(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 10000
        connection.readTimeout = 10000
        connection.requestMethod = "GET"
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "FloatingClock/1.0 github.com/KirillKharlan/ui")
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
