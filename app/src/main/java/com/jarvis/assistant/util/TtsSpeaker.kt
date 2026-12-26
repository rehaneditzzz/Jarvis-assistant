package com.jarvis.assistant.util

import android.content.Context
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

/**
 * Jarvis-style voice: British male voice chunta hai (Iron-Man wali feel),
 * pitch halki neeche + rate natural. Falls back gracefully agar British
 * voice phone me na ho.
 */
class TtsSpeaker(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                applyJarvisVoice(KeysStore.ttsLang)
                ready = true
            }
        }
    }

    fun setLanguage(langTag: String) {
        KeysStore.ttsLang = langTag
        applyJarvisVoice(langTag)
    }

    private fun applyJarvisVoice(langTag: String) {
        val engine = tts ?: return
        val locale = localeFrom(langTag)
        engine.language = locale
        // Jarvis feel: pitch thodi neeche, rate natural
        engine.setPitch(0.86f)
        engine.setSpeechRate(0.98f)
        try {
            val voices: List<Voice> = engine.voices?.toList() ?: emptyList()
            if (voices.isEmpty()) return
            val lang = langTag.substringBefore("-").lowercase()
            val wantCountry = langTag.substringAfter("-", "").uppercase()
            val scored = voices
                .filter { it.locale?.language?.lowercase() == lang }
                .sortedByDescending { v ->
                    var score = 0
                    val name = v.name.lowercase()
                    val country = (v.locale?.country ?: "").uppercase()
                    if (country == wantCountry && wantCountry.isNotBlank()) score += 10
                    if (country == "GB") score += 6
                    if (name.contains("male")) score += 5
                    if (name.contains("network")) score += 3
                    score += (v.quality ?: 0) / 100
                    score
                }
            scored.firstOrNull()?.let { engine.voice = it }
        } catch (_: Exception) {
            // Voice selection fail ho to default voice hi chalegi
        }
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        if (text.isBlank()) { onDone?.invoke(); return }
        if (!ready) {
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                speak(text, onDone)
            }, 400)
            return
        }
        val id = "jarvis_${System.currentTimeMillis()}"
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { onDone?.invoke() }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { onDone?.invoke() }
        })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        } else {
            @Suppress("DEPRECATION")
            val params = HashMap<String, String>()
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params)
        }
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
    }

    private fun localeFrom(tag: String): Locale = try {
        val parts = tag.split("-")
        if (parts.size == 2) Locale(parts[0], parts[1]) else Locale(tag)
    } catch (e: Exception) {
        Locale.UK
    }
}
