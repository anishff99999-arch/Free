package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val provider: String,
    val lastMessagePreview: String,
    val messageCount: Int,
    val pinned: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"]), Index(value = ["createdAtMillis"])]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val content: String,
    val provider: String,
    val imageUri: String? = null,
    val sourcesSerialized: String = "",
    val createdAtMillis: Long,
    val isError: Boolean = false
)

@Entity(tableName = "smart_memories")
data class SmartMemoryEntity(
    @PrimaryKey val id: String,
    val category: String,
    val content: String,
    val approved: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)
