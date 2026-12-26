package com.jarvis.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import com.jarvis.assistant.service.VoiceAssistantService
import com.jarvis.assistant.util.KeysStore
import com.jarvis.assistant.util.StatusBus

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var startBtn: Button
    private var serviceRunning = false

    private val statusListener = StatusBus.StatusListener { state, text ->
        if (text.isNotBlank()) statusText.text = text
        when (state) {
            StatusBus.STATE_HEARING -> statusText.text = "👂 Sun raha hoon... $text"
            StatusBus.STATE_THINKING -> statusText.text = "🧠 Soch raha hoon... $text"
            StatusBus.STATE_SPEAKING -> statusText.text = "🔊 $text"
            StatusBus.STATE_LISTENING -> {
                statusText.text = "✅ Jarvis ready hai. Bolo: \"Jarvis\""
                serviceRunning = true
                startBtn.text = getString(R.string.stop)
            }
            StatusBus.STATE_IDLE -> {
                if (text.isNotBlank()) statusText.text = text
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KeysStore.init(this)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.status)
        startBtn = findViewById(R.id.startBtn)
        val talkBtn: Button = findViewById(R.id.talkBtn)
        val accBtn: Button = findViewById(R.id.accBtn)
        val keysBtn: Button = findViewById(R.id.keysBtn)

        StatusBus.addStatusListener(statusListener)

        if (!KeysStore.hasKeys()) {
            statusText.text = "Pehele API Keys add karo (neeche button hai)"
        }

        startBtn.setOnClickListener {
            if (serviceRunning) {
                StatusBus.emitControl(StatusBus.ACTION_STOP)
                serviceRunning = false
                startBtn.text = getString(R.string.start)
                statusText.text = getString(R.string.status_idle)
            } else {
                onStartClicked()
            }
        }

        talkBtn.setOnClickListener {
            if (!serviceRunning) {
                Toast.makeText(this, "Pehle START JARVIS dabao", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            StatusBus.emitControl(StatusBus.ACTION_MANUAL)
            statusText.text = "👂 Sun raha hoon... bolo"
        }

        accBtn.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        keysBtn.setOnClickListener {
            startActivity(Intent(this, KeysActivity::class.java))
        }
    }

    private fun onStartClicked() {
        if (!KeysStore.canStart()) {
            Toast.makeText(this, "Pehle Gemini key daalo (Picovoice optional hai)", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, KeysActivity::class.java))
            return
        }
        val needed = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.SEND_SMS // ho to SMS bina khole bhej dega, na ho to composer khulega
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = needed.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), REQ_PERMS)
            return
        }
        startJarvisService()
    }

    private fun startJarvisService() {
        val intent = Intent(this, VoiceAssistantService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            serviceRunning = true
            startBtn.text = getString(R.string.stop)
            statusText.text = "Jarvis start ho raha hai... Bolo: \"Jarvis\""
        } catch (e: Exception) {
            Toast.makeText(this, "Start nahi hua: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMS) {
            val micIdx = permissions.indexOf(Manifest.permission.RECORD_AUDIO)
            val micGranted = micIdx >= 0 && grantResults.getOrNull(micIdx) ==
                PackageManager.PERMISSION_GRANTED
            if (micGranted) {
                startJarvisService()
            } else {
                Toast.makeText(
                    this,
                    "Mic permission zaruri hai. Settings > Apps > Jarvis > Permissions se Allow karo.",
                    Toast.LENGTH_LONG
                ).show()
                val i = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
                startActivity(i)
            }
        }
    }

    override fun onDestroy() {
        StatusBus.removeStatusListener(statusListener)
        super.onDestroy()
    }

    companion object {
        private const val REQ_PERMS = 1001
    }
}
