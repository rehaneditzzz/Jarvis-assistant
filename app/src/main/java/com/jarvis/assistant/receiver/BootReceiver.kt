package com.jarvis.assistant.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.jarvis.assistant.service.VoiceAssistantService
import com.jarvis.assistant.util.KeysStore

/**
 * Phone restart ke baad Jarvis ko wapas auto-start karta hai
 * (sirf tab jab keys pehle se save hon).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        KeysStore.init(context)
        if (!KeysStore.canStart()) return
        try {
            val svc = Intent(context, VoiceAssistantService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(svc)
            } else {
                context.startService(svc)
            }
        } catch (e: Exception) {
            // Android 12+ background FGS start restrictions — user app kholega to START dabaa sakta hai.
            // Crash nahi karna hai, bas chup chaap ignore.
        }
    }
}
