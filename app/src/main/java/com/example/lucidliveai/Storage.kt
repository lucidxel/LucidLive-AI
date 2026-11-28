package com.example.lucidliveai

import android.content.Context
import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

// ════════════════════════════════════════════════════════════════════
//  MODELS + STORAGE
// ════════════════════════════════════════════════════════════════════

@Immutable
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

@Immutable
data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val messages: List<ChatMessage> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)

class LucidStorage(context: Context) {
    private val prefs = context.getSharedPreferences("lucidlive_ai_prefs", Context.MODE_PRIVATE)

    var userName: String?
        get() = prefs.getString("user_name", null)
        set(value) = prefs.edit().putString("user_name", value).apply()

    var isDark: Boolean
        get() = prefs.getBoolean("dark_theme", false)
        set(value) = prefs.edit().putBoolean("dark_theme", value).apply()

    /** true — прозрачность и анимации включены; false — лёгкий режим для слабых телефонов */
    var fxEnabled: Boolean
        get() = prefs.getBoolean("fx_enabled", true)
        set(value) = prefs.edit().putBoolean("fx_enabled", value).apply()

    /** true — настоящее размытие фона за панелями (liquid glass); false — только прозрачность */
    var blurEnabled: Boolean
        get() = prefs.getBoolean("blur_enabled", true)
        set(value) = prefs.edit().putBoolean("blur_enabled", value).apply()

    var model: String
        get() = prefs.getString("model", "Zen 2.8") ?: "Zen 2.8"
        set(value) = prefs.edit().putString("model", value).apply()

    fun saveSessions(sessions: List<ChatSession>) {
        val arr = JSONArray()
        for (s in sessions) {
            val mArr = JSONArray()
            for (m in s.messages.takeLast(200)) {
                mArr.put(
                    JSONObject().put("id", m.id).put("text", m.text)
                        .put("isUser", m.isUser).put("timestamp", m.timestamp)
                )
            }
            arr.put(
                JSONObject().put("id", s.id).put("title", s.title)
                    .put("updatedAt", s.updatedAt).put("messages", mArr)
            )
        }
        prefs.edit().putString("chat_sessions", arr.toString()).apply()
    }

    fun loadSessions(): List<ChatSession> {
        val raw = prefs.getString("chat_sessions", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val ma = o.getJSONArray("messages")
                ChatSession(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    updatedAt = o.getLong("updatedAt"),
                    messages = List(ma.length()) { j ->
                        val m = ma.getJSONObject(j)
                        ChatMessage(m.getString("id"), m.getString("text"), m.getBoolean("isUser"), m.getLong("timestamp"))
                    }
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

