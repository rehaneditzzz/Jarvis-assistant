package com.jarvis.assistant.domain

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.telephony.SmsManager
import com.jarvis.assistant.service.JarvisAccessibilityService

/**
 * Turns a Gemini functionCall into a real on-device action.
 * Returns a short string that Jarvis will speak back to the user.
 */
class CommandExecutor(private val context: Context) {

    fun execute(name: String, args: Map<String, Any?>, onDone: (String) -> Unit) {
        try {
            val msg = when (name) {
                "open_app" -> openApp(str(args["name"]))
                "call_contact" -> callContact(str(args["target"]))
                "send_sms" -> sendSms(str(args["contact"]), str(args["message"]))
                "send_whatsapp" -> sendWhatsApp(str(args["contact"]), str(args["message"]))
                "set_alarm" -> setAlarm(str(args["time"]), str(args["label"]))
                "set_timer" -> setTimer(num(args["seconds"]))
                "toggle_wifi" -> toggleWifi(str(args["state"]))
                "toggle_bluetooth" -> toggleBluetooth(str(args["state"]))
                "web_search" -> webSearch(str(args["query"]))
                "open_url" -> openUrl(str(args["url"]))
                "toggle_torch" -> toggleTorch(str(args["state"]))
                "volume_up" -> adjustVolume(true)
                "volume_down" -> adjustVolume(false)
                "device_action" -> deviceAction(str(args["action"]))
                else -> "I don't know that command."
            }
            onDone(msg)
        } catch (e: Exception) {
            onDone("Sorry, that failed: ${e.message}")
        }
    }

    private fun str(v: Any?): String = (v as? String)?.trim() ?: ""
    private fun num(v: Any?): Int = when (v) {
        is Number -> v.toInt()
        is String -> v.toIntOrNull() ?: 0
        else -> 0
    }

    private fun hasPermission(p: String): Boolean =
        context.packageManager.checkPermission(p, context.packageName) == PackageManager.PERMISSION_GRANTED

    private fun openApp(name: String): String {
        if (name.isEmpty()) return "Which app should I open?"
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        val match = apps.firstOrNull { ai ->
            val label = pm.getApplicationLabel(ai).toString().lowercase()
            label == name.lowercase() || label.contains(name.lowercase())
        }
        return if (match != null) {
            val launch = pm.getLaunchIntentForPackage(match.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                "Opening ${pm.getApplicationLabel(match)}"
            } else "I can't launch ${match.packageName}"
        } else {
            webSearch("$name app")
            "No app named $name, searching the web instead"
        }
    }

    private fun resolveNumber(target: String): String {
        if (target.any { it.isDigit() }) {
            val digits = target.filter { it.isDigit() || it == '+' }
            if (digits.length >= 6) return digits
        }
        if (hasPermission(Manifest.permission.READ_CONTACTS)) {
            val cur = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.Contacts.DISPLAY_NAME} LIKE ?",
                arrayOf("%$target%"),
                null
            )
            cur?.use {
                if (it.moveToFirst()) {
                    val num = it.getString(0)?.filter { c -> c.isDigit() || c == '+' } ?: ""
                    if (num.isNotEmpty()) return num
                }
            }
        }
        return ""
    }

    private fun callContact(target: String): String {
        val number = resolveNumber(target)
        if (number.isEmpty()) return "I couldn't find $target"
        val intent = if (hasPermission(Manifest.permission.CALL_PHONE)) {
            Intent(Intent.ACTION_CALL, Uri.parse("tel:$number"))
        } else {
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return "Calling $target"
    }

    private fun sendSms(contact: String, message: String): String {
        if (contact.isEmpty() || message.isEmpty()) return "Tell me who and what to send."
        val number = resolveNumber(contact)
        if (number.isEmpty()) return "I couldn't find $contact"
        if (hasPermission(Manifest.permission.SEND_SMS)) {
            try {
                @Suppress("DEPRECATION")
                val sms: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
                } else {
                    SmsManager.getDefault()
                }
                sms.sendTextMessage(number, null, message, null, null)
                return "Message bhej diya $contact ko"
            } catch (_: Exception) {
                // neeche composer fallback chalega
            }
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply {
            putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "SMS khol raha hoon $contact ke liye"
    }

    private fun normalizePhone(number: String): String {
        val n = number.filter { it.isDigit() || it == '+' }
        return if (n.startsWith("+")) n else "+91$n" // default India; change for your country
    }

    private fun sendWhatsApp(contact: String, message: String): String {
        if (contact.isEmpty() || message.isEmpty()) return "Tell me who and what to send."
        val raw = if (contact.any { it.isDigit() }) contact else resolveNumber(contact)
        if (raw.isEmpty()) return "I couldn't find $contact"
        val phone = normalizePhone(raw).replace("+", "")
        val url = "https://api.whatsapp.com/send?phone=$phone&text=${Uri.encode(message)}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        val svc = JarvisAccessibilityService.instance
        if (svc != null) {
            val handler = Handler(Looper.getMainLooper())
            listOf(1800L, 3500L, 6000L).forEach { delay ->
                handler.postDelayed({ try { svc.clickWhatsAppSend() } catch (_: Exception) {} }, delay)
            }
        }
        return "WhatsApp par $contact ko message bhej raha hoon"
    }

    private fun parseTime(time: String): Pair<Int, Int>? {
        val t = time.lowercase().replace(" ", "")
        val m = Regex("(\\d{1,2}):(\\d{2})").find(t)
        if (m != null) {
            var h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            if (t.contains("pm") && h < 12) h += 12
            if (t.contains("am") && h == 12) h = 0
            return h to min
        }
        val h12 = Regex("(\\d{1,2})(am|pm)").find(t)
        if (h12 != null) {
            var h = h12.groupValues[1].toInt()
            val ap = h12.groupValues[2]
            if (ap == "pm" && h < 12) h += 12
            if (ap == "am" && h == 12) h = 0
            return h to 0
        }
        return null
    }

    private fun setAlarm(time: String, label: String): String {
        if (time.isEmpty()) return "What time should I set?"
        val (h, min) = parseTime(time) ?: return "I couldn't understand the time $time"
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, h)
            putExtra(AlarmClock.EXTRA_MINUTES, min)
            if (label.isNotEmpty()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Setting alarm for ${"%02d".format(h)}:${"%02d".format(min)}"
    }

    private fun setTimer(seconds: Int): String {
        if (seconds <= 0) return "For how long should I set the timer?"
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Timer set for $seconds seconds"
    }

    @Suppress("DEPRECATION")
    private fun toggleWifi(state: String): String {
        val on = state.lowercase() != "off"
        return try {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE)
                as? android.net.wifi.WifiManager
            if (wifi != null && hasPermission(Manifest.permission.CHANGE_NETWORK_STATE)) {
                wifi.isWifiEnabled = on
                "WiFi turned ${if (on) "on" else "off"}"
            } else {
                // Android 10+ restricts programmatic toggling; open the panel
                context.startActivity(
                    Intent(Settings.Panel.ACTION_WIFI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Open WiFi settings to turn it ${if (on) "on" else "off"}"
            }
        } catch (e: Exception) {
            "I couldn't change WiFi"
        }
    }

    @Suppress("DEPRECATION")
    private fun toggleBluetooth(state: String): String {
        val on = state.lowercase() != "off"
        return try {
            val adapter = BluetoothAdapter.getDefaultAdapter() ?: return "Bluetooth not available"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
            ) return "Please grant Bluetooth permission first"
            if (on) { if (!adapter.isEnabled) adapter.enable() }
            else adapter.disable()
            "Bluetooth turned ${if (on) "on" else "off"}"
        } catch (e: Exception) {
            "I couldn't change Bluetooth"
        }
    }

    private fun webSearch(query: String): String {
        if (query.isEmpty()) return "What should I search for?"
        return try {
            val intent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                putExtra("query", query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Searching $query"
        } catch (e: Exception) {
            val i2 = Intent(Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i2)
            "Searching $query"
        }
    }

    private fun openUrl(url: String): String {
        if (url.isEmpty()) return "Which link should I open?"
        val u = if (url.startsWith("http")) url else "https://$url"
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Opening the link"
    }

    private fun deviceAction(action: String): String {
        val svc = JarvisAccessibilityService.instance
            ?: return "Please enable Jarvis in Accessibility settings first."
        return when (action) {
            "home" -> { svc.global(AccessibilityService.GLOBAL_ACTION_HOME); "Going home" }
            "back" -> { svc.global(AccessibilityService.GLOBAL_ACTION_BACK); "Back" }
            "recents" -> { svc.global(AccessibilityService.GLOBAL_ACTION_RECENTS); "Recent apps" }
            "notifications" -> { svc.global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS); "Notifications" }
            "quick_settings" -> { svc.global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS); "Quick settings" }
            "read_screen" -> svc.readScreen() ?: "There is nothing on screen to read"
            "screenshot" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    svc.global(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
                    "Screenshot le liya, sir"
                } else "Is phone par screenshot nahi hoga"
            }
            "brightness_up" -> adjustBrightness(true)
            "brightness_down" -> adjustBrightness(false)
            else -> "Unknown action"
        }
    }

    private fun toggleTorch(state: String): String {
        val on = state.lowercase() != "off"
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull { cid ->
                val ch = cm.getCameraCharacteristics(cid)
                ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull() ?: return "Torch available nahi hai"
            cm.setTorchMode(id, on)
            if (on) "Torch on kar diya, sir" else "Torch band kar diya, sir"
        } catch (e: Exception) {
            "Torch nahi chala: ${e.message}"
        }
    }

    private fun adjustVolume(up: Boolean): String {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI
            )
            if (up) "Volume badha diya, sir" else "Volume kam kar diya, sir"
        } catch (e: Exception) {
            "Volume change nahi hua"
        }
    }

    private fun adjustBrightness(up: Boolean): String {
        return try {
            if (!Settings.System.canWrite(context)) {
                context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return "Brightness ke liye display settings khol raha hoon"
            }
            val cur = Settings.System.getInt(
                context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 100)
            val nv = (cur + if (up) 40 else -40).coerceIn(10, 255)
            Settings.System.putInt(
                context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, nv)
            if (up) "Brightness badha di, sir" else "Brightness kam kar di, sir"
        } catch (e: Exception) {
            "Brightness change nahi hui"
        }
    }
}
