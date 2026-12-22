package com.example.floatingclock

import android.app.*
import android.content.*
import android.graphics.Color
import android.net.TrafficStats
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.TextView
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private var panel: TextView? = null
    private lateinit var params: WindowManager.LayoutParams
    private val handler = Handler(Looper.getMainLooper())
    private var hiddenUntil = 0L
    private var oldRx = TrafficStats.getTotalRxBytes()
    private var oldTx = TrafficStats.getTotalTxBytes()
    private var oldTime = SystemClock.elapsedRealtime()

    private var weatherInfo: WeatherClient.WeatherInfo? = null
    private var weatherLoading = false
    private var weatherCityRequested = ""
    private var lastWeatherRequest = 0L
    private var weatherFailed = false
    private val weatherRefreshInterval = 30 * 60 * 1000L

    private val ticker = object : Runnable {
        override fun run() {
            updateWeatherIfNeeded()
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    fun hideFor(millis: Long) {
        hiddenUntil = max(hiddenUntil, SystemClock.elapsedRealtime() + millis)
        refresh()
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val channel = NotificationChannel("clock", "Плавающие часы", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = Notification.Builder(this, "clock")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Плавающая панель активна")
            .setContentText("Нажми, чтобы открыть настройки")
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .addAction(Notification.Action.Builder(null, "Скрыть на 10 сек",
                PendingIntent.getService(this, 1,
                    Intent(this, OverlayService::class.java).setAction(ACTION_HIDE),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build())
            .build()
        startForeground(10, notification)
        if (intent?.action == ACTION_HIDE) hiddenUntil = SystemClock.elapsedRealtime() + 10_000

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        showPanel()
        handler.removeCallbacks(ticker)
        updateWeatherIfNeeded()
        refresh()
        handler.post(ticker)
        return START_STICKY
    }

    private fun windowFlags(clickThrough: Boolean): Int {
        var value = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            @Suppress("DEPRECATION") WindowManager.LayoutParams.FLAG_DITHER
        if (clickThrough) value = value or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return value
    }

    private fun windowAlpha(clickThrough: Boolean): Float {
        val opacity = AppPrefs.prefs(this)
            .getInt(AppPrefs.TEXT_OPACITY, 100)
            .coerceIn(10, 100) / 100f

        // Android 12+ limits pass-through touches through untrusted overlays
        // whose combined opacity is above the system obscuring threshold.
        return if (clickThrough) minOf(opacity, 0.79f) else opacity
    }

    private fun showPanel() {
        if (panel != null) return
        val prefs = AppPrefs.prefs(this)
        val clickThrough = AppPrefs.enabled(this, AppPrefs.CLICK_THROUGH, false)

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            windowFlags(clickThrough),
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("x", 16)
            y = prefs.getInt("y", 100)
            alpha = windowAlpha(clickThrough)
            // Эксперимент для MIUI/HyperOS: система может не включать в захват окно с этим именем.
            title = "com.miui.screenrecorder"
        }

        val view = TextView(this).apply {
            setTextColor(prefs.getInt(AppPrefs.TEXT_COLOR, Color.BLACK))
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setShadowLayer(dp(3).toFloat(), 0f, 0f, Color.WHITE)
            setPadding(0, 0, 0, 0)
            includeFontPadding = false
            background = null
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        view.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = params.x
                    startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (e.rawX - downX).toInt()
                    params.y = startY + (e.rawY - downY).toInt()
                    wm.updateViewLayout(v, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    prefs.edit().putInt("x", params.x).putInt("y", params.y).apply()
                    true
                }
                else -> true
            }
        }

        panel = view
        wm.addView(view, params)
    }

    private fun updateWeatherIfNeeded() {
        val prefs = AppPrefs.prefs(this)
        val city = prefs.getString(AppPrefs.WEATHER_CITY, "").orEmpty()
        val enabled = AppPrefs.enabled(this, AppPrefs.AIR_TEMP) ||
            AppPrefs.enabled(this, AppPrefs.WEATHER)
        if (!enabled || city.isBlank() || weatherLoading) return

        val now = SystemClock.elapsedRealtime()
        val cityChanged = city != weatherCityRequested
        val timeToRefresh = now - lastWeatherRequest >= weatherRefreshInterval
        if (!cityChanged && !timeToRefresh) return

        weatherCityRequested = city
        lastWeatherRequest = now
        weatherLoading = true
        WeatherClient.fetch(city) { result ->
            weatherLoading = false
            if (AppPrefs.prefs(this).getString(AppPrefs.WEATHER_CITY, "").orEmpty() != city) {
                return@fetch
            }
            result.onSuccess {
                weatherInfo = it
                weatherFailed = false
            }.onFailure {
                // Оставляем прошлые данные и повторяем через минуту.
                weatherFailed = true
                lastWeatherRequest = SystemClock.elapsedRealtime() - weatherRefreshInterval + 60_000
            }
            refresh()
        }
    }

    private fun refresh() {
        val view = panel ?: return
        val prefs = AppPrefs.prefs(this)
        val clickThrough = AppPrefs.enabled(this, AppPrefs.CLICK_THROUGH, false)
        val newFlags = windowFlags(clickThrough)
        val newAlpha = windowAlpha(clickThrough)

        if (params.flags != newFlags || params.alpha != newAlpha) {
            params.flags = newFlags
            params.alpha = newAlpha
            try {
                wm.updateViewLayout(view, params)
            } catch (_: Exception) {
            }
        }
        val textColor = prefs.getInt(AppPrefs.TEXT_COLOR, Color.BLACK)
        view.setTextColor(textColor)
        view.setShadowLayer(
            dp(3).toFloat(), 0f, 0f,
            if (Color.luminance(textColor) > 0.5f) Color.BLACK else Color.WHITE
        )

        val lines = mutableListOf<String>()
        if (AppPrefs.enabled(this, AppPrefs.CLOCK)) {
            lines += LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
        }
        if (AppPrefs.enabled(this, AppPrefs.DATE)) {
            val d = LocalDate.now()
            lines += d.format(DateTimeFormatter.ofPattern(
                if (AppPrefs.enabled(this, AppPrefs.DATE_YEAR)) "dd.MM.uuuu" else "dd.MM"
            )) + " | " + d.dayOfWeek.value
        }
        if (AppPrefs.enabled(this, AppPrefs.NETWORK)) lines += networkSpeed()
        if (AppPrefs.enabled(this, AppPrefs.TEMP)) lines += "${cpuTemp()} / ${batteryTemp()}"
        if (AppPrefs.enabled(this, AppPrefs.FPS)) lines += "FPS —"
        @Suppress("DEPRECATION")
        if (AppPrefs.enabled(this, AppPrefs.HZ)) {
            lines += "${wm.defaultDisplay.refreshRate.toInt()} Hz"
        }

        val city = prefs.getString(AppPrefs.WEATHER_CITY, "").orEmpty()
        val info = weatherInfo?.takeIf { it.city == city }
        if (AppPrefs.enabled(this, AppPrefs.AIR_TEMP)) {
            val value = info?.let { WeatherClient.formatTemperature(it.temperature) }
                ?: "—"
            lines += value
        }
        if (AppPrefs.enabled(this, AppPrefs.WEATHER)) {
            val value = info?.icon ?: "—"
            lines += value
        }

        if (AppPrefs.enabled(this, AppPrefs.CUSTOM, false)) {
            val custom = prefs.getString("custom_text", "").orEmpty()
            if (custom.isNotBlank()) lines += custom
        }

        view.text = lines.joinToString("  •  ")
        view.visibility = when {
            lines.isEmpty() -> View.GONE
            SystemClock.elapsedRealtime() < hiddenUntil -> View.INVISIBLE
            else -> View.VISIBLE
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun networkSpeed(): String {
        val now = SystemClock.elapsedRealtime()
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        val seconds = max(0.001, (now - oldTime) / 1000.0)
        val result = if (rx < 0 || tx < 0 || oldRx < 0 || oldTx < 0) "↓ — ↑ —"
        else "↓ ${format((rx - oldRx).coerceAtLeast(0) / seconds)} ↑ ${format((tx - oldTx).coerceAtLeast(0) / seconds)}"
        oldRx = rx
        oldTx = tx
        oldTime = now
        return result
    }

    private fun format(value: Double): String =
        if (value >= 1024 * 1024) String.format(Locale.US, "%.1f MB/s", value / (1024 * 1024))
        else String.format(Locale.US, "%.1f KB/s", value / 1024)

    private fun batteryTemp(): String {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val raw = intent?.getIntExtra("temperature", -1) ?: -1
        return if (raw > 0) (raw / 10f).roundToInt().toString() else "—"
    }

    // Публичного API нет: читаем системные датчики, на части устройств доступ закрыт.
    private fun cpuTemp(): String {
        val zones = File("/sys/class/thermal").listFiles().orEmpty()
        val values = zones.filter { it.name.startsWith("thermal_zone") }.mapNotNull { zone ->
            try {
                val type = File(zone, "type").readText().trim().lowercase(Locale.US)
                if (listOf("cpu", "soc", "tsens").none { it in type }) return@mapNotNull null
                val raw = File(zone, "temp").readText().trim().toFloat()
                val celsius = if (raw > 1000) raw / 1000 else raw
                celsius.takeIf { it in 10f..130f }
            } catch (_: Exception) {
                null
            }
        }
        return values.maxOrNull()?.roundToInt()?.toString() ?: "—"
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel = null
        instance = null
        super.onDestroy()
    }

    companion object {
        var instance: OverlayService? = null
            private set
        private const val ACTION_HIDE = "com.example.floatingclock.HIDE"
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
