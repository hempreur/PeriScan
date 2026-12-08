package com.periscang20.app.scanner

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent

/**
 * Capture des lecteurs de codes-barres en mode « clavier » (scanner Honeywell non réclamé,
 * lecteur Bluetooth HID type Eyoyo…) : le lecteur « tape » le code très vite puis Entrée.
 *
 * Seules les touches d'un clavier physique sont concernées (jamais le clavier à l'écran).
 * Un code est retenu s'il fait au moins [MIN_LENGTH] caractères, tapés à moins de
 * [MAX_GAP_MS] ms d'intervalle, et terminé par Entrée ou Tabulation.
 */
class KeyboardWedgeCapture(private val onCode: (String) -> Unit) {
    private val buffer = StringBuilder()
    private var lastKeyAt = 0L

    /** Retourne true si l'évènement a été consommé (il ne doit pas atteindre l'interface). */
    fun handle(event: KeyEvent): Boolean {
        if (!isPhysicalKeyboard(event)) return false
        return process(event.action == KeyEvent.ACTION_DOWN, event.keyCode, event.unicodeChar, SystemClock.uptimeMillis())
    }

    /** Logique de capture, indépendante d'Android (testable). */
    fun process(down: Boolean, keyCode: Int, unicodeChar: Int, now: Long): Boolean {
        if (!down) return buffer.isNotEmpty() || keyCode == KeyEvent.KEYCODE_ENTER
        if (buffer.isNotEmpty() && now - lastKeyAt > MAX_GAP_MS) buffer.clear()
        lastKeyAt = now
        when (keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_TAB -> {
                val code = buffer.toString().trim()
                buffer.clear()
                if (code.length >= MIN_LENGTH) { onCode(code); return true }
                return false
            }
        }
        if (unicodeChar <= 0 || Character.isISOControl(unicodeChar)) return buffer.isNotEmpty()
        buffer.append(unicodeChar.toChar())
        return true
    }

    private fun isPhysicalKeyboard(event: KeyEvent): Boolean {
        if (event.deviceId == KeyCharacterMap.VIRTUAL_KEYBOARD) return false
        val device = event.device ?: return false
        if (device.isVirtual) return false
        return (event.source and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD
    }

    companion object {
        const val MIN_LENGTH = 4
        const val MAX_GAP_MS = 120L
    }
}
