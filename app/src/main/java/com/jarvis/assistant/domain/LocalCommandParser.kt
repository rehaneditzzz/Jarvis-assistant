package com.jarvis.assistant.domain

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class LocalResult
data class LocalAnswer(val text: String) : LocalResult()
data class LocalAction(val name: String, val args: Map<String, Any?> = emptyMap()) : LocalResult()

/**
 * Bina internet / Gemini ke turant chalne wale commands.
 * Roz ke 99% kaam (WhatsApp, call, alarm, torch, wifi, volume...) yahi handle
 * karta hai — isiliye koi quota/limit wala error kabhi nahi aayega.
 * Sirf jo yahan na mile, wahi Gemini ko jata hai.
 */
object LocalCommandParser {

    private val hindiNums = mapOf(
        "ek" to 1, "do" to 2, "teen" to 3, "chaar" to 4, "paanch" to 5,
        "chhah" to 6, "chhe" to 6, "saat" to 7, "aath" to 8, "nau" to 9,
        "das" to 10, "gyarah" to 11, "barah" to 12, "terah" to 13,
        "chaudah" to 14, "pandrah" to 15, "solah" to 16, "satrah" to 17,
        "atharah" to 18, "unnis" to 19, "bees" to 20, "tees" to 30, "chaalis" to 40
    )

    fun parse(rawOriginal: String): LocalResult? {
        val raw = rawOriginal.trim()
        val s = raw.lowercase().trimEnd('.', '!', '?')
        if (s.isBlank()) return null

        // ---- Time / Date jawab (turant, bina net) ----
        if (s.contains("time kya") || s == "time batao" || s.contains("samay kya") || s.contains("kitne baje")) {
            val t = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date())
            return LocalAnswer("Abhi samay hai $t, sir.")
        }
        if (s.contains("date kya") || s.contains("tarikh kya") || s.contains("aaj kaun sa din") ||
            s.contains("aaj kaunsa din") || s.contains("din kya hai")
        ) {
            val d = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(Date())
            return LocalAnswer("Aaj $d hai, sir.")
        }

        // ---- Greeting ----
        if (s in setOf("hello", "hi", "hey", "hello jarvis", "hi jarvis", "hey jarvis")) {
            return LocalAnswer("Hello sir, main hazir hoon. Kya kaam karoon?")
        }

        // ---- Torch ----
        if (s.contains("torch") || s.contains("flashlight") || s.contains("flash light")) {
            val on = !isOff(s)
            return LocalAction("toggle_torch", mapOf("state" to if (on) "on" else "off"))
        }

        // ---- Screenshot ----
        if (s.contains("screenshot") || s.contains("screen shot")) {
            return LocalAction("device_action", mapOf("action" to "screenshot"))
        }

        // ---- Volume ----
        if (s.contains("volume") || s.contains("awaz")) {
            return if (s.contains("kam") || s.contains("dheere") || s.contains("down") || s.contains("band")) {
                LocalAction("volume_down")
            } else LocalAction("volume_up")
        }

        // ---- Brightness ----
        if (s.contains("brightness")) {
            val up = s.contains("badhao") || s.contains("teez") || s.contains("up") || s.contains("zyada")
            return LocalAction("device_action", mapOf("action" to if (up) "brightness_up" else "brightness_down"))
        }

        // ---- WiFi / Bluetooth ----
        if (s.contains("wifi") || s.contains("wi-fi") || s.contains("wi fi")) {
            return LocalAction("toggle_wifi", mapOf("state" to if (isOff(s)) "off" else "on"))
        }
        if (s.contains("bluetooth")) {
            return LocalAction("toggle_bluetooth", mapOf("state" to if (isOff(s)) "off" else "on"))
        }

        // ---- WhatsApp (pehle, kyunki isme 'message' aata hai) ----
        if (s.contains("whatsapp")) {
            if (s.contains("bhejo") || s.contains("message") || s.contains("msg") || s.contains("bolo") || s.contains("likho")) {
                val contact = cleanContact(s)
                val msg = extractMessage(raw, s)
                if (contact.isNotBlank() && msg.isNotBlank() && !msg.equals(s, true)) {
                    return LocalAction("send_whatsapp", mapOf("contact" to contact, "message" to msg))
                }
            }
            return LocalAction("open_app", mapOf("name" to "WhatsApp"))
        }

        // ---- SMS ----
        if (s.contains("sms") || ((s.contains("message") || s.contains("msg")) && s.contains("bhejo"))) {
            val contact = cleanContact(s)
            val msg = extractMessage(raw, s)
            if (contact.isNotBlank() && msg.isNotBlank() && !msg.equals(s, true)) {
                return LocalAction("send_sms", mapOf("contact" to contact, "message" to msg))
            }
        }

        // ---- Call ----
        if (s.contains("call") || s.contains("phone lagao") || s.contains("phone karo")) {
            val stop = setOf("call", "karo", "kar", "do", "phone", "lagao", "ko", "mujhe", "please", "karna", "kijiye")
            val target = s.split(Regex("[^a-z0-9+ ]")).filter { it.isNotBlank() && it !in stop }.joinToString(" ").trim()
            if (target.isNotBlank()) return LocalAction("call_contact", mapOf("target" to target))
        }

        // ---- Alarm ----
        if (s.contains("alarm")) {
            val (hour, minute) = extractTime(s) ?: return null
            val ampm = when {
                s.contains("shaam") || s.contains("raat") || s.contains("evening") || s.contains("pm") || s.contains("PM") -> "PM"
                s.contains("subah") || s.contains("morning") || s.contains("am") -> "AM"
                hour in 1..7 -> "AM"
                hour in 8..12 -> "AM"
                else -> "PM"
            }
            val h12 = if (hour > 12) hour - 12 else hour.coerceAtLeast(1)
            val timeStr = "$h12:${"%02d".format(minute)} $ampm"
            return LocalAction("set_alarm", mapOf("time" to timeStr, "label" to "Jarvis alarm"))
        }

        // ---- Timer ----
        if (s.contains("timer")) {
            val value = Regex("""(\d+)""").find(s)?.groupValues?.get(1)?.toIntOrNull()
                ?: findHindiNumber(s) ?: return null
            val seconds = when {
                s.contains("ghanta") || s.contains("ghante") || s.contains("hour") -> value * 3600
                s.contains("second") || s.contains("sekand") || s.contains("sec") -> value
                else -> value * 60 // minute default
            }
            return LocalAction("set_timer", mapOf("seconds" to seconds))
        }

        // ---- Screen / navigation ----
        if (s.contains("screen") && (s.contains("padho") || s.contains("kya hai") || s.contains("read") || s.contains("batao"))) {
            return LocalAction("device_action", mapOf("action" to "read_screen"))
        }
        if (s.contains("pichhe") || s.contains("peeche") || (s.contains("back") && !s.contains("background"))) {
            return LocalAction("device_action", mapOf("action" to "back"))
        }
        if (s.contains("recent")) return LocalAction("device_action", mapOf("action" to "recents"))
        if (s.contains("notification")) return LocalAction("device_action", mapOf("action" to "notifications"))
        if (s.contains("quick setting")) return LocalAction("device_action", mapOf("action" to "quick_settings"))
        if (s == "home" || s.contains("home par jao") || s.contains("home chalo") || s.contains("home screen")) {
            return LocalAction("device_action", mapOf("action" to "home"))
        }

        // ---- App kholo ----
        if (s.contains("kholo") || s.contains("open") || s.contains("launch") || s.contains("shuru karo")) {
            val app = s.replace(Regex("""\b(kholo|khul|open|launch|karo|kar|do|shuru|please|app)\b"""), " ")
                .replace(Regex("\\s+"), " ").trim()
            if (app.isNotBlank() && app.length < 40 && !app.contains("alarm") && !app.contains("timer")) {
                return LocalAction("open_app", mapOf("name" to app))
            }
        }

        return null // baaki sab Gemini ke liye
    }

    private fun isOff(s: String): Boolean =
        s.contains("band") || s.contains("off") || s.contains("nikalo") || s.contains("bujh")

    private fun cleanContact(s: String): String {
        var c = s.substringBefore(" ko ").trim()
        c = c.replace("whatsapp par", "").replace("whatsapp pe", "")
            .replace("whatsapp", "").replace("sms", "")
            .replace("message bhejo", "").replace("msg karo", "").replace("message", "")
            .replace("bhejo", "").replace("par", "").trim()
        c = c.removePrefix("mujhe ").trim()
        return c
    }

    private fun extractMessage(rawOriginal: String, s: String): String {
        // "... ki MESSAGE" wala hissa (original casing ke saath)
        val idx = s.lastIndexOf(" ki ")
        if (idx >= 0 && idx + 4 <= rawOriginal.length) {
            val m = rawOriginal.substring(idx + 4).trim().trimEnd('.', '!')
            if (m.isNotBlank()) return m
        }
        // "bhejo" ke baad wala hissa
        val idx2 = s.lastIndexOf("bhejo")
        if (idx2 >= 0 && idx2 + 5 <= rawOriginal.length) {
            val m = rawOriginal.substring(idx2 + 5).trim().trimStart(':', ',').trim()
                .removePrefix("ki ").trim()
            if (m.isNotBlank()) return m
        }
        return ""
    }

    private fun findHindiNumber(s: String): Int? {
        val tokens = s.split(Regex("[^a-z]+"))
        for (t in tokens) {
            hindiNums[t]?.let { return it }
        }
        return null
    }

    private fun extractTime(s: String): Pair<Int, Int>? {
        val m = Regex("""(\d{1,2})(?::(\d{2}))?""").find(s)
        if (m != null) {
            val h = m.groupValues[1].toIntOrNull() ?: return null
            val min = m.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
            if (h in 0..23) return h to min
        }
        val h = findHindiNumber(s) ?: return null
        return h to 0
    }
}
