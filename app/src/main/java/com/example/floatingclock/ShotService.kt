package com.example.floatingclock

import android.accessibilityservice.AccessibilityService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Обе кнопки громкости: скрыть часы и сделать скриншот.
 * Первое нажатие придерживается, чтобы громкость не менялась и её панель не попала в кадр.
 */
class ShotService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val held = mutableSetOf<Int>()
    private var pendingKey = 0
    private var combo = false

    private val changeVolume = object : Runnable {
        override fun run() {
            if (pendingKey !in held) return
            adjust(pendingKey)
            handler.postDelayed(this, 100)
        }
    }

    private var waiting = false
    private val firstStep = Runnable {
        waiting = false
        changeVolume.run()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val key = event.keyCode
        if (key != KeyEvent.KEYCODE_VOLUME_UP && key != KeyEvent.KEYCODE_VOLUME_DOWN) return false

        if (event.action == KeyEvent.ACTION_UP) {
            if (!held.remove(key)) return false
            // Короткое нажатие: отпустили раньше, чем истекло ожидание.
            if (waiting && key == pendingKey) {
                cancel()
                adjust(key)
            } else if (key == pendingKey) {
                cancel()
            }
            if (held.isEmpty()) combo = false
            return true
        }

        if (event.repeatCount > 0) return key in held
        val screenOn = getSystemService(PowerManager::class.java).isInteractive
        if (OverlayService.instance == null || !screenOn || Build.VERSION.SDK_INT < 28) return false

        held += key
        if (held.size == 2) {
            if (!combo) {
                combo = true
                cancel()
                OverlayService.instance?.hideFor(1500)
                handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) }, 300)
            }
        } else {
            combo = false
            cancel()
            pendingKey = key
            waiting = true
            handler.postDelayed(firstStep, 350)
        }
        return true
    }

    private fun cancel() {
        waiting = false
        handler.removeCallbacks(firstStep)
        handler.removeCallbacks(changeVolume)
    }

    private fun adjust(key: Int) {
        val direction = if (key == KeyEvent.KEYCODE_VOLUME_UP) AudioManager.ADJUST_RAISE
        else AudioManager.ADJUST_LOWER
        getSystemService(AudioManager::class.java).adjustSuggestedStreamVolume(
            direction, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI
        )
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        OverlayService.instance?.reattach()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        OverlayService.instance?.reattach()
        return super.onUnbind(intent)
    }

    companion object {
        var instance: ShotService? = null
            private set
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        cancel()
        super.onDestroy()
    }
}
