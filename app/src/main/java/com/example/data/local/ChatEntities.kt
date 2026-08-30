package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter

@Entity(tableName = "chat_sessions")
data class ChatSession(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false
)

enum class MessageSender {
    USER,
    AI,
    SYSTEM
}

enum class MessageStatus {
    SENDING,
    SENT,
    STREAMING,
    ERROR
}

class ChatConverters {
    @TypeConverter
    fun fromSender(sender: MessageSender?): String {
        return sender?.name ?: MessageSender.USER.name
    }

    @TypeConverter
    fun toSender(value: String?): MessageSender {
        return try {
            if (value != null) MessageSender.valueOf(value) else MessageSender.USER
        } catch (_: Exception) {
            MessageSender.USER
        }
    }

    @TypeConverter
    fun fromStatus(status: MessageStatus?): String {
        return status?.name ?: MessageStatus.SENT.name
    }

    @TypeConverter
    fun toStatus(value: String?): MessageStatus {
        return try {
            if (value != null) MessageStatus.valueOf(value) else MessageStatus.SENT
        } catch (_: Exception) {
            MessageStatus.SENT
        }
    }
}

@Entity(tableName = "chat_messages")
data class ChatMessage(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val chatId: Long,
    val sender: MessageSender,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val status: MessageStatus = MessageStatus.SENT,
    val errorMessage: String? = null
)
