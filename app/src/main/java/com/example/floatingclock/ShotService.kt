package com.example.floatingclock

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/** Обе кнопки громкости: скрыть часы, сделать скриншот, вернуть часы. */
class ShotService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val pressed = mutableSetOf<Int>()
    private val consumed = mutableSetOf<Int>()

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val key = event.keyCode
        if (key != KeyEvent.KEYCODE_VOLUME_UP && key != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (event.action == KeyEvent.ACTION_UP) {
            pressed -= key
            return consumed.remove(key)
        }
        if (event.repeatCount > 0) return key in consumed
        pressed += key
        if (pressed.size < 2 || Build.VERSION.SDK_INT < 28) return false
        consumed += key
        OverlayService.instance?.hideFor(1500)
        handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) }, 300)
        return true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
}
