package com.meemo.app.core

enum class ChatSender {
    USER,
    MEEMO,
    SYSTEM
}

data class ChatMessage(
    val id: Long,
    val sender: ChatSender,
    val text: String,
    val timestampLabel: String,
    val isError: Boolean = false
)

data class VoiceOption(
    val name: String,
    val displayLabel: String,
    val localeTag: String,
    val isOffline: Boolean,
    val isHighQuality: Boolean = false,
    val score: Int = 0
)
