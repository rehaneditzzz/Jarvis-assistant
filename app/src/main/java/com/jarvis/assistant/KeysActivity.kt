package com.jarvis.assistant

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.Toast
import android.app.Activity
import com.jarvis.assistant.util.KeysStore

class KeysActivity : Activity() {

    private data class Lang(val label: String, val tag: String) {
        override fun toString() = label
    }

    private val languages = listOf(
        Lang("English (US)", "en-US"),
        Lang("English (India)", "en-IN"),
        Lang("Hindi (हिन्दी)", "hi-IN"),
        Lang("Hinglish / Hindi (India) mix", "hi-IN")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KeysStore.init(this)
        setContentView(R.layout.activity_keys)

        val geminiEdit: EditText = findViewById(R.id.geminiEdit)
        val picoEdit: EditText = findViewById(R.id.picoEdit)
        val sttSpinner: Spinner = findViewById(R.id.sttSpinner)
        val ttsSpinner: Spinner = findViewById(R.id.ttsSpinner)
        val saveBtn: Button = findViewById(R.id.saveBtn)
        val testBtn: Button = findViewById(R.id.testBtn)

        geminiEdit.setText(KeysStore.geminiKey)
        picoEdit.setText(KeysStore.picovoiceKey)

        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, languages)
        sttSpinner.adapter = adapter
        ttsSpinner.adapter = adapter
        sttSpinner.setSelection(idxOf(KeysStore.sttLang))
        ttsSpinner.setSelection(idxOf(KeysStore.ttsLang))

        saveBtn.setOnClickListener {
            KeysStore.geminiKey = geminiEdit.text.toString()
            KeysStore.picovoiceKey = picoEdit.text.toString()
            KeysStore.sttLang = languages[sttSpinner.selectedItemPosition].tag
            KeysStore.ttsLang = languages[ttsSpinner.selectedItemPosition].tag
            Toast.makeText(this, "✅ Keys save ho gayi. Ab wapas jaake START JARVIS dabao", Toast.LENGTH_LONG).show()
            finish()
        }

        testBtn.setOnClickListener {
            // Gemini key page kholo (browser me)
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/app/apikey"))
            startActivity(i)
            Toast.makeText(this, "Gemini key: 'Create API key' dabao. Picovoice: console.picovoice.ai", Toast.LENGTH_LONG).show()
        }
    }

    private fun idxOf(tag: String): Int {
        val i = languages.indexOfFirst { it.tag == tag }
        return if (i >= 0) i else 0
    }
}
