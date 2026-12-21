package com.example.floatingclock

import android.content.Context

object AppPrefs {
    const val CLOCK = "clock"
    const val DATE = "date"
    const val NETWORK = "network"
    const val TEMP = "temperature"
    const val FPS = "fps"
    const val HZ = "hz"
    const val CUSTOM = "custom"
    const val AIR_TEMP = "air_temperature"
    const val WEATHER = "weather"
    const val WEATHER_CITY = "weather_city"

    fun prefs(context: Context) =
        context.getSharedPreferences("floating_clock", Context.MODE_PRIVATE)

    fun enabled(context: Context, key: String, default: Boolean = true) =
        prefs(context).getBoolean(key, default)
}
