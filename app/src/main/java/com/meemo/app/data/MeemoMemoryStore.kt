package com.meemo.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.meemo.app.core.ChatMessage
import com.meemo.app.core.ChatSender
import java.util.Locale

enum class MemoryCategory(val label: String) {
    PREFERENCE("PREF"),
    FACT("FACT"),
    GOAL("GOAL"),
    NOTE("NOTE")
}

data class MemoryEntry(
    val id: Long,
    val content: String,
    val category: MemoryCategory = MemoryCategory.NOTE,
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Pure-Kotlin memory detection & prompt formatting helpers (unit-testable on JVM).
 */
object MemoryHelper {
    private val triggers = listOf(
        "remember that ", "remember ", "yaad rakhna ", "yaad rakho ", "save this ", "note that "
    )

    fun extractMemoryToSave(userText: String): String? {
        val raw = userText.trim()
        val lower = raw.lowercase(Locale.ENGLISH)
        for (t in triggers) {
            val idx = lower.indexOf(t)
            if (idx >= 0) {
                val extracted = raw.substring(idx + t.length).trim().trim('"', '\'', '.', '!')
                if (extracted.length >= 3) return extracted
            }
        }
        return null
    }

    fun formatForSystemPrompt(memories: List<MemoryEntry>): String {
        if (memories.isEmpty()) return ""
        val lines = memories.take(20).joinToString("\n") { "- [${it.category.label}] ${it.content}" }
        return "\nUser-approved saved memories (use naturally when relevant):\n$lines"
    }
}

/**
 * Phase 4 Local Persistent Memory & Chat History Database.
 * Uses Android's built-in SQLiteOpenHelper (zero KSP/kapt build fragility, instant compile on CI,
 * 100% local private storage across app restarts).
 */
class MeemoMemoryStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_MEMORIES (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                content TEXT NOT NULL,
                category TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_CHAT (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                sender TEXT NOT NULL,
                text TEXT NOT NULL,
                timestamp_label TEXT NOT NULL,
                is_error INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun getAllMemories(): List<MemoryEntry> {
        val list = mutableListOf<MemoryEntry>()
        readableDatabase.rawQuery(
            "SELECT id, content, category, created_at FROM $TABLE_MEMORIES ORDER BY created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val catName = c.getString(2)
                val cat = MemoryCategory.entries.firstOrNull { it.name == catName } ?: MemoryCategory.NOTE
                list.add(
                    MemoryEntry(
                        id = c.getLong(0),
                        content = c.getString(1),
                        category = cat,
                        createdAtMs = c.getLong(3)
                    )
                )
            }
        }
        return list
    }

    fun addMemory(content: String, category: MemoryCategory = MemoryCategory.NOTE): MemoryEntry {
        val clean = content.trim()
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("content", clean)
            put("category", category.name)
            put("created_at", now)
        }
        val id = writableDatabase.insert(TABLE_MEMORIES, null, values)
        return MemoryEntry(id = id, content = clean, category = category, createdAtMs = now)
    }

    fun updateMemory(id: Long, newContent: String, category: MemoryCategory) {
        val values = ContentValues().apply {
            put("content", newContent.trim())
            put("category", category.name)
        }
        writableDatabase.update(TABLE_MEMORIES, values, "id = ?", arrayOf(id.toString()))
    }

    fun deleteMemory(id: Long) {
        writableDatabase.delete(TABLE_MEMORIES, "id = ?", arrayOf(id.toString()))
    }

    fun clearAllMemories() {
        writableDatabase.delete(TABLE_MEMORIES, null, null)
    }

    fun saveChatMessage(sender: ChatSender, text: String, timestampLabel: String, isError: Boolean = false): ChatMessage {
        val values = ContentValues().apply {
            put("sender", sender.name)
            put("text", text)
            put("timestamp_label", timestampLabel)
            put("is_error", if (isError) 1 else 0)
        }
        val id = writableDatabase.insert(TABLE_CHAT, null, values)
        return ChatMessage(id = id, sender = sender, text = text, timestampLabel = timestampLabel, isError = isError)
    }

    fun loadRecentChatMessages(limit: Int = 40): List<ChatMessage> {
        val list = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, sender, text, timestamp_label, is_error FROM $TABLE_CHAT ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val sender = ChatSender.entries.firstOrNull { it.name == c.getString(1) } ?: ChatSender.MEEMO
                list.add(
                    ChatMessage(
                        id = c.getLong(0),
                        sender = sender,
                        text = c.getString(2),
                        timestampLabel = c.getString(3),
                        isError = c.getInt(4) == 1
                    )
                )
            }
        }
        return list.reversed()
    }

    fun clearChatHistory() {
        writableDatabase.delete(TABLE_CHAT, null, null)
    }

    companion object {
        private const val DB_NAME = "meemo_memory.db"
        private const val DB_VERSION = 1
        private const val TABLE_MEMORIES = "memories"
        private const val TABLE_CHAT = "chat_messages"
    }
}
