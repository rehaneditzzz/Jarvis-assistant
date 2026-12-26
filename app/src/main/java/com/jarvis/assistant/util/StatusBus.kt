package com.jarvis.assistant.util

import android.content.Context
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Halka in-app listener bus (LocalBroadcastManager ki jagah) —
 * APK size kam aur koi extra library dependency nahi.
 */
object StatusBus {
    const val ACTION = "jarvis.status"
    const val EXTRA_STATE = "state"
    const val EXTRA_TEXT = "text"

    const val STATE_IDLE = "idle"
    const val STATE_LISTENING = "listening"   // waiting for wake word
    const val STATE_HEARING = "hearing"       // capturing command
    const val STATE_THINKING = "thinking"     // talking to Gemini
    const val STATE_SPEAKING = "speaking"     // TTS replying

    // Control actions sent from the UI to the service
    const val ACTION_MANUAL = "jarvis.manual"
    const val ACTION_STOP = "jarvis.stop"

    fun interface StatusListener {
        fun onStatus(state: String, text: String)
    }

    fun interface ControlListener {
        fun onControl(action: String)
    }

    private val listeners = CopyOnWriteArrayList<StatusListener>()

    @Volatile
    var controlListener: ControlListener? = null

    fun send(context: Context?, state: String, text: String = "") {
        for (l in listeners) {
            try { l.onStatus(state, text) } catch (_: Exception) {}
        }
    }

    fun addStatusListener(l: StatusListener) { listeners.addIfAbsent(l) }
    fun removeStatusListener(l: StatusListener) { listeners.remove(l) }

    fun emitControl(action: String) {
        try { controlListener?.onControl(action) } catch (_: Exception) {}
    }
}
