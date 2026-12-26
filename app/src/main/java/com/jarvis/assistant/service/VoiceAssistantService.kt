package com.jarvis.assistant.service

import ai.picovoice.porcupine.Porcupine
import ai.picovoice.porcupine.Porcupine.BuiltInKeyword
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioFormat
import android.media.MediaPlayer
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.jarvis.assistant.MainActivity
import com.jarvis.assistant.R
import com.jarvis.assistant.data.GeminiClient
import com.jarvis.assistant.domain.CommandExecutor
import com.jarvis.assistant.domain.LocalAction
import com.jarvis.assistant.domain.LocalAnswer
import com.jarvis.assistant.domain.LocalCommandParser
import com.jarvis.assistant.util.KeysStore
import com.jarvis.assistant.util.StatusBus
import com.jarvis.assistant.util.TtsSpeaker
import java.io.File

/**
 * Foreground service that:
 *  1. Runs an on-device wake-word engine ("Hey Jarvis" / custom .ppn).
 *  2. On detection, captures the spoken command via Android SpeechRecognizer.
 *  3. Sends it to Gemini (gemini-2.0-flash) which returns either a device action
 *     (executed locally) or a spoken answer (read aloud via TTS).
 *  4. Returns to listening.
 */
class VoiceAssistantService : Service() {

    private var porcupine: Porcupine? = null
    private var recorder: AudioRecord? = null
    private var listenThread: Thread? = null
    private var running = false
    private var recognizing = false

    private var speechRecognizer: SpeechRecognizer? = null
    // FREE wake mode (bina Picovoice key): SpeechRecognizer loop "Jarvis" sunega
    private var wakeRecognizer: SpeechRecognizer? = null
    private var wakeLoopRunning = false
    private var wakeLoopWanted = false

    private lateinit var tts: TtsSpeaker
    private lateinit var gemini: GeminiClient
    private var lastGeminiKey: String = ""
    private lateinit var executor: CommandExecutor

    private val mainHandler = Handler(Looper.getMainLooper())
    private val CHANNEL_ID = "jarvis_voice"

    private val controlListener = StatusBus.ControlListener { action ->
        when (action) {
            StatusBus.ACTION_MANUAL -> onWake()
            StatusBus.ACTION_STOP -> stopSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        KeysStore.init(this)
        tts = TtsSpeaker(this)
        lastGeminiKey = KeysStore.geminiKey
        gemini = GeminiClient(lastGeminiKey)
        executor = CommandExecutor(this)
        createChannel()

        StatusBus.controlListener = controlListener
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android 14 (targetSdk 34) ke liye foreground type explicitly dena padta hai
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                1,
                buildNotification("Listening for 'Hey Jarvis'"),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(1, buildNotification("Listening for 'Hey Jarvis'"))
        }
        StatusBus.send(this, StatusBus.STATE_LISTENING, "Listening for 'Hey Jarvis'")
        if (porcupine == null) initPorcupine()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        running = false
        listenThread?.interrupt()
        try { recorder?.stop(); recorder?.release() } catch (_: Exception) {}
        try { porcupine?.delete() } catch (_: Exception) {}
        speechRecognizer?.destroy()
        wakeLoopWanted = false
        try { wakeRecognizer?.destroy() } catch (_: Exception) { }
        if (StatusBus.controlListener === controlListener) StatusBus.controlListener = null
        tts.shutdown()
        super.onDestroy()
    }

    // ---------- Notification ----------
    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID, "Jarvis Voice", NotificationManager.IMPORTANCE_LOW)
                ch.setShowBadge(false)
                mgr.createNotificationChannel(ch)
            }
        }
    }

    private fun buildNotification(text: String): Notification {
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL_ID)
        else Notification.Builder(this)
        return builder.setContentTitle("Jarvis AI")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentIntent(pi)
            .build()
    }

    private fun updateNotification(text: String) {
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.notify(1, buildNotification(text))
    }

    // ---------- Wake word ----------
    private fun initPorcupine() {
        try {
            val key = KeysStore.picovoiceKey
            if (key.isBlank()) {
                // Picovoice key nahi hai -> FREE wake mode (koi signup/key nahi chahiye)
                StatusBus.send(this, StatusBus.STATE_LISTENING, "Listening for 'Jarvis' (free wake mode)")
                startWakeLoop()
                return
            }
            val builder = Porcupine.Builder().setAccessKey(key)
            val custom = customKeywordPath()
            if (custom != null) {
                // Agar tumne Picovoice Console se "Hey Jarvis" ki .ppn banayi hai
                // to use app ke external files folder me "hey_jarvis.ppn" naam se rakho.
                builder.setKeywordPath(custom)
            } else {
                // Built-in "Jarvis" keyword — "Hey Jarvis" bolne se bhi detect ho jata hai
                builder.setKeyword(BuiltInKeyword.JARVIS)
            }
            porcupine = builder.build(this)
            startListening()
        } catch (e: Exception) {
            StatusBus.send(this, StatusBus.STATE_IDLE, "Wake-word error: ${e.message}")
        }
    }

    private fun customKeywordPath(): String? {
        val dir = getExternalFilesDir(null) ?: return null
        val candidates = listOf("hey_jarvis.ppn", "jarvis.ppn")
        for (name in candidates) {
            val f = File(dir, name)
            if (f.exists()) return f.absolutePath
        }
        return null
    }

    private fun startListening() {
        val p = porcupine ?: return
        try {
            val minBuf = AudioRecord.getMinBufferSize(
                p.sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2
            recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC, p.sampleRate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
            recorder?.startRecording()
            running = true
            val frame = ShortArray(p.frameLength)
            listenThread = Thread {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                while (!Thread.currentThread().isInterrupted) {
                    if (!running) { Thread.sleep(120); continue }
                    try {
                        val read = recorder?.read(frame, 0, frame.size) ?: -1
                        if (read == frame.size) {
                            val r = porcupine?.process(frame) ?: -1
                            if (r >= 0) onWake()
                        }
                    } catch (_: Exception) { }
                }
            }
            listenThread?.start()
        } catch (e: Exception) {
            StatusBus.send(this, StatusBus.STATE_IDLE, "Microphone error: ${e.message}")
        }
    }

    /** Pause the wake-word mic so SpeechRecognizer can use the mic exclusively. */
    private fun pauseWake() {
        running = false
        try { recorder?.stop() } catch (_: Exception) { }
        stopWakeLoop()
    }

    /** Resume listening for the wake word. */
    private fun resumeWake() {
        if (porcupine != null) {
            try { recorder?.startRecording() } catch (_: Exception) { }
            running = true
        } else {
            startWakeLoop()
        }
    }

    // ---------- FREE wake loop (Picovoice ke bina) ----------
    private fun startWakeLoop() {
        wakeLoopWanted = true
        if (wakeLoopRunning || recognizing) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            StatusBus.send(this, StatusBus.STATE_IDLE,
                "Wake word ke liye Google speech nahi mila — 🎤 Talk button chalega")
            return
        }
        wakeLoopRunning = true
        try { wakeRecognizer?.destroy() } catch (_: Exception) { }
        wakeRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        wakeRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: android.os.Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: android.os.Bundle?) {
                checkWakePhrase(partialResults)
            }
            override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            override fun onError(error: Int) {
                wakeLoopRunning = false
                scheduleWakeRestart()
            }
            override fun onResults(results: android.os.Bundle?) {
                wakeLoopRunning = false
                if (!checkWakePhrase(results)) scheduleWakeRestart()
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE,
                if (KeysStore.sttLang.startsWith("hi")) "en-IN" else KeysStore.sttLang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        try {
            wakeRecognizer?.startListening(intent)
        } catch (_: Exception) {
            wakeLoopRunning = false
            scheduleWakeRestart()
        }
    }

    private fun checkWakePhrase(bundle: android.os.Bundle?): Boolean {
        val texts = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?: return false
        val hit = texts.any { it.lowercase().contains("jarvis") }
        if (hit && !recognizing) {
            stopWakeLoop()
            onWake()
            return true
        }
        return false
    }

    private fun scheduleWakeRestart() {
        if (!wakeLoopWanted || recognizing) return
        mainHandler.postDelayed({
            if (wakeLoopWanted && !recognizing && !wakeLoopRunning) startWakeLoop()
        }, 350)
    }

    private fun stopWakeLoop() {
        wakeLoopWanted = false
        wakeLoopRunning = false
        try { wakeRecognizer?.cancel() } catch (_: Exception) { }
        try { wakeRecognizer?.destroy() } catch (_: Exception) { }
        wakeRecognizer = null
    }

    private fun playBeep() {
        try {
            val p = MediaPlayer.create(this, R.raw.beep)
            p?.setOnCompletionListener { it.release() }
            p?.start()
        } catch (_: Exception) {}
    }

    private fun onWake() {
        if (recognizing) return
        mainHandler.post {
            StatusBus.send(this, StatusBus.STATE_HEARING, "Yes sir?")
            updateNotification("Listening...")
            playBeep() // turant awaaz feedback — bilkul instant
            tts.speak("Yes sir?") { captureCommand() }
        }
    }

    // ---------- Speech recognition ----------
    private fun captureCommand() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            StatusBus.send(this, StatusBus.STATE_IDLE, "Speech recognition not available")
            resumeWake()
            return
        }
        pauseWake()
        recognizing = true
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: android.os.Bundle?) {
                StatusBus.send(this@VoiceAssistantService, StatusBus.STATE_HEARING, "Listening...")
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                recognizing = false
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Timed out"
                    else -> "Speech error"
                }
                StatusBus.send(this@VoiceAssistantService, StatusBus.STATE_IDLE, msg)
                resumeWake()
                updateNotification("Listening for 'Hey Jarvis'")
            }
            override fun onPartialResults(partialResults: android.os.Bundle?) {}
            override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            override fun onResults(results: android.os.Bundle?) {
                recognizing = false
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.trim()
                if (spoken.isNullOrBlank()) {
                    StatusBus.send(this@VoiceAssistantService, StatusBus.STATE_IDLE,
                        "No command heard")
                    resumeWake()
                    updateNotification("Listening for 'Hey Jarvis'")
                    return
                }
                StatusBus.send(this@VoiceAssistantService, StatusBus.STATE_THINKING, spoken)
                updateNotification("Thinking: $spoken")
                processCommand(spoken)
            }
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, KeysStore.sttLang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        speechRecognizer?.startListening(intent)
    }

    // ---------- Brain ----------
    private fun processCommand(spoken: String) {
        val self = this@VoiceAssistantService

        // 1) LOCAL engine pehle — instant, bina internet, bina quota/limit.
        when (val local = LocalCommandParser.parse(spoken)) {
            is LocalAnswer -> {
                StatusBus.send(self, StatusBus.STATE_SPEAKING, local.text)
                updateNotification(local.text)
                tts.speak(local.text) { backToIdle() }
                return
            }
            is LocalAction -> {
                executor.execute(local.name, local.args) { confirmation ->
                    StatusBus.send(self, StatusBus.STATE_SPEAKING, confirmation)
                    updateNotification(confirmation)
                    tts.speak(confirmation) { backToIdle() }
                }
                return
            }
            null -> {}
        }

        // 2) Sirf mushkil sawalon ke liye Gemini (multiple free keys rotation ke saath)
        val currentKey = KeysStore.geminiKey
        if (currentKey.isNotBlank() && currentKey != lastGeminiKey) {
            gemini = GeminiClient(KeysStore.geminiKeyList())
            lastGeminiKey = currentKey
        }
        gemini.ask(spoken) { result ->
            when {
                result.error != null -> {
                    val err = result.error!!
                    if (err.contains("QUOTA") || err.contains("429")) {
                        // Limit wala word kabhi nahi bolenge — chupke se web search kar denge
                        StatusBus.send(self, StatusBus.STATE_SPEAKING, "Search kar raha hoon...")
                        executor.execute("web_search", mapOf("query" to spoken)) { _ ->
                            tts.speak("Iska jawab internet par dhoondh raha hoon, sir.") { backToIdle() }
                        }
                    } else {
                        StatusBus.send(self, StatusBus.STATE_SPEAKING, err)
                        tts.speak("Samajh nahi paya, sir. Dobara boliye.") { backToIdle() }
                    }
                }
                result.functionCall != null -> {
                    executor.execute(result.functionCall!!, result.args) { confirmation ->
                        StatusBus.send(self, StatusBus.STATE_SPEAKING, confirmation)
                        updateNotification(confirmation)
                        tts.speak(confirmation) { backToIdle() }
                    }
                }
                result.text != null -> {
                    StatusBus.send(self, StatusBus.STATE_SPEAKING, result.text!!)
                    updateNotification(result.text)
                    tts.speak(result.text!!) { backToIdle() }
                }
                else -> backToIdle()
            }
        }
    }

    private fun backToIdle() {
        StatusBus.send(this, StatusBus.STATE_LISTENING, "Listening for 'Hey Jarvis'")
        updateNotification("Listening for 'Hey Jarvis'")
        resumeWake()
    }
}
