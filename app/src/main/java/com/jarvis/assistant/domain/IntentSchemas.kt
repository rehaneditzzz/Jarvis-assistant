package com.jarvis.assistant.domain

import org.json.JSONArray
import org.json.JSONObject

/**
 * Function (tool) definitions we expose to Gemini. The model returns a functionCall
 * that CommandExecutor turns into a real device action.
 */
object IntentSchemas {

    fun toJson(): String {
        val arr = JSONArray()
        arr.put(func("open_app", "Open an installed application by name.",
            obj(mapOf("name" to strParam("App name, e.g. WhatsApp, YouTube, Camera, Settings"))),
            listOf("name")))
        arr.put(func("call_contact", "Call a person by name or phone number.",
            obj(mapOf("target" to strParam("Contact name or phone number"))), listOf("target")))
        arr.put(func("send_sms", "Send an SMS text message.",
            obj(mapOf(
                "contact" to strParam("Contact name or number"),
                "message" to strParam("Message body to send")
            )), listOf("contact", "message")))
        arr.put(func("send_whatsapp", "Send a WhatsApp message.",
            obj(mapOf(
                "contact" to strParam("Contact name or number (with country code)"),
                "message" to strParam("Message body to send")
            )), listOf("contact", "message")))
        arr.put(func("set_alarm", "Set a clock alarm.",
            obj(mapOf(
                "time" to strParam("Time like '7:30 AM' or '22:00'"),
                "label" to strParam("Optional label for the alarm")
            )), listOf("time")))
        arr.put(func("set_timer", "Start a countdown timer.",
            obj(mapOf("seconds" to numParam("Duration in seconds"))), listOf("seconds")))
        arr.put(func("toggle_wifi", "Turn WiFi on or off.",
            obj(mapOf("state" to enumParam("on", "off"))), listOf("state")))
        arr.put(func("toggle_bluetooth", "Turn Bluetooth on or off.",
            obj(mapOf("state" to enumParam("on", "off"))), listOf("state")))
        arr.put(func("web_search", "Search the web for something.",
            obj(mapOf("query" to strParam("Search query"))), listOf("query")))
        arr.put(func("open_url", "Open a web page URL.",
            obj(mapOf("url" to strParam("Full https URL"))), listOf("url")))
        arr.put(func("toggle_torch", "Turn phone flashlight/torch on or off.",
            obj(mapOf("state" to enumParam("on", "off"))), listOf("state")))
        arr.put(func("volume_up", "Increase media volume by one step.", obj(emptyMap()), emptyList()))
        arr.put(func("volume_down", "Decrease media volume by one step.", obj(emptyMap()), emptyList()))
        arr.put(func("device_action", "Control the device UI (needs Accessibility enabled).",
            obj(mapOf("action" to enumParam("home", "back", "recents", "notifications", "quick_settings", "read_screen", "screenshot", "brightness_up", "brightness_down"))),
            listOf("action")))
        return arr.toString()
    }

    private fun func(name: String, desc: String, params: JSONObject, required: List<String>): JSONObject {
        return JSONObject().apply {
            put("name", name)
            put("description", desc)
            put("parameters", JSONObject().apply {
                put("type", "object")
                put("properties", params)
                put("required", JSONArray(required))
            })
        }
    }

    private fun obj(map: Map<String, JSONObject>) = JSONObject().apply {
        map.forEach { (k, v) -> put(k, v) }
    }

    private fun strParam(desc: String) = JSONObject().put("type", "string").put("description", desc)
    private fun numParam(desc: String) = JSONObject().put("type", "number").put("description", desc)
    private fun enumParam(vararg values: String): JSONObject {
        val a = JSONArray()
        values.forEach { a.put(it) }
        return JSONObject().put("type", "string").put("enum", a)
    }
}
