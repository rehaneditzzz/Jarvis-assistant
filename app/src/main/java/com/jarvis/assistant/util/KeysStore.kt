package com.jarvis.assistant.util

import android.content.Context
import android.content.SharedPreferences

object KeysStore {
    private const val PREFS = "jarvis_prefs"
    private const val K_GEMINI = "gemini_key"
    private const val K_PICO = "picovoice_key"
    private const val K_STT = "stt_lang"
    private const val K_TTS = "tts_lang"

    private lateinit var prefs: SharedPreferences
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    private fun p(): SharedPreferences {
        if (!::prefs.isInitialized) {
            val ctx = appContext ?: throw IllegalStateException("KeysStore.init() pehle call karo")
            prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
        return prefs
    }

    var geminiKey: String
        get() = p().getString(K_GEMINI, "") ?: ""
        set(v) = p().edit().putString(K_GEMINI, v.trim()).apply()

    var picovoiceKey: String
        get() = p().getString(K_PICO, "") ?: ""
        set(v) = p().edit().putString(K_PICO, v.trim()).apply()

    // Speech-to-text language (e.g. "en-US", "hi-IN")
    var sttLang: String
        get() = p().getString(K_STT, "en-IN") ?: "en-IN"
        set(v) = p().edit().putString(K_STT, v).apply()

    // Text-to-speech language (e.g. "en-US", "hi-IN")
    var ttsLang: String
        get() = p().getString(K_TTS, "en-GB") ?: "en-GB"
        set(v) = p().edit().putString(K_TTS, v).apply()

    fun hasKeys(): Boolean = geminiKey.isNotBlank() && picovoiceKey.isNotBlank()

    /** Sirf Gemini key zaroori hai. Picovoice key na ho to free wake-mode chalega. */
    fun canStart(): Boolean = geminiKeyList().isNotEmpty()

    /** Gemini key field me comma/semicolon/newline se alag kai free keys daal sakte ho —
     *  ek ka quota khatm ho to Jarvis khud dusri par switch ho jata hai. */
    fun geminiKeyList(): List<String> =
        geminiKey.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
}
