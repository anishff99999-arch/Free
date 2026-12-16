package com.example.data.repository

import com.example.data.cloud.CloudSyncRepository
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatSessionEntity
import com.example.data.local.NovaDao
import com.example.data.local.SmartMemoryEntity
import com.example.domain.ChatMessage
import com.example.domain.ChatRole
import com.example.domain.ChatSession
import com.example.domain.MemoryCategory
import com.example.domain.SmartMemory
import com.example.domain.WebSource
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class NovaRepository(
    private val dao: NovaDao,
    private val cloudSync: CloudSyncRepository
) {
    fun observeSessions(query: String = ""): Flow<List<ChatSession>> {
        val sourceFlow = if (query.isBlank()) {
            dao.observeAllSessions()
        } else {
            dao.searchSessions(query.trim())
        }
        return sourceFlow.map { list -> list.map { it.toDomain() } }
    }

    fun observeMessages(sessionId: String): Flow<List<ChatMessage>> {
        return dao.observeMessagesForSession(sessionId).map { list ->
            list.map { it.toDomain() }
        }
    }

    fun searchAllMessages(query: String): Flow<List<ChatMessage>> {
        return dao.searchMessages(query.trim()).map { list ->
            list.map { it.toDomain() }
        }
    }

    suspend fun getMessagesOnce(sessionId: String): List<ChatMessage> {
        return dao.getMessagesForSessionOnce(sessionId).map { it.toDomain() }
    }

    fun observeAllMemories(): Flow<List<SmartMemory>> {
        return dao.observeAllMemories().map { list -> list.map { it.toDomain() } }
    }

    suspend fun getApprovedMemoriesOnce(): List<SmartMemory> {
        return dao.getApprovedMemoriesOnce().map { it.toDomain() }
    }

    suspend fun createNewSession(provider: String, title: String = "New Conversation"): ChatSession {
        val now = System.currentTimeMillis()
        val id = "sess_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val session = ChatSession(
            id = id,
            title = title,
            provider = provider,
            lastMessagePreview = "",
            messageCount = 0,
            pinned = false,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        dao.upsertSession(session.toEntity())
        return session
    }

    suspend fun saveMessage(message: ChatMessage, syncToCloud: Boolean) {
        dao.upsertMessage(message.toEntity())
        val existing = dao.getSessionById(message.sessionId)
        val count = dao.getMessagesForSessionOnce(message.sessionId).size
        val now = System.currentTimeMillis()
        val generatedTitle = if (existing == null || existing.title == "New Conversation") {
            if (message.role == ChatRole.USER) {
                message.content.trim().lineSequence().firstOrNull().orEmpty().take(48)
                    .ifBlank { "New Conversation" }
            } else {
                existing?.title ?: "New Conversation"
            }
        } else {
            existing.title
        }

        val updatedSession = ChatSession(
            id = message.sessionId,
            title = generatedTitle,
            provider = message.provider.ifBlank { existing?.provider ?: "gemini" },
            lastMessagePreview = message.content.trim().take(160),
            messageCount = count,
            pinned = existing?.pinned ?: false,
            createdAtMillis = existing?.createdAtMillis ?: now,
            updatedAtMillis = now
        )
        dao.upsertSession(updatedSession.toEntity())

        if (syncToCloud && Firebase.auth.currentUser != null) {
            cloudSync.syncSession(updatedSession)
            cloudSync.syncMessage(message)
        }
    }

    suspend fun deleteMessage(messageId: String) {
        dao.deleteMessage(messageId)
    }

    suspend fun togglePinSession(sessionId: String, pinned: Boolean, syncToCloud: Boolean) {
        val now = System.currentTimeMillis()
        dao.updateSessionPinned(sessionId, pinned, now)
        if (syncToCloud && Firebase.auth.currentUser != null) {
            dao.getSessionById(sessionId)?.toDomain()?.let { cloudSync.syncSession(it) }
        }
    }

    suspend fun deleteSession(sessionId: String, syncToCloud: Boolean) {
        dao.deleteSession(sessionId)
        if (syncToCloud && Firebase.auth.currentUser != null) {
            cloudSync.deleteSession(sessionId)
        }
    }

    suspend fun clearAllSessions() {
        dao.clearAllSessions()
    }

    suspend fun addOrUpdateMemory(
        content: String,
        category: MemoryCategory,
        approved: Boolean = true,
        existingId: String? = null,
        syncToCloud: Boolean = false
    ): SmartMemory {
        val now = System.currentTimeMillis()
        val id = existingId ?: "mem_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val memory = SmartMemory(
            id = id,
            category = category,
            content = content.trim().take(500),
            approved = approved,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        dao.upsertMemory(memory.toEntity())
        if (syncToCloud && Firebase.auth.currentUser != null) {
            cloudSync.syncMemory(memory)
        }
        return memory
    }

    suspend fun deleteMemory(memoryId: String, syncToCloud: Boolean) {
        dao.deleteMemory(memoryId)
        if (syncToCloud && Firebase.auth.currentUser != null) {
            cloudSync.deleteMemory(memoryId)
        }
    }

    suspend fun clearAllMemories() {
        dao.clearAllMemories()
    }

    suspend fun mergeCloudMemories(cloudMemories: List<SmartMemory>) {
        cloudMemories.forEach { memory ->
            dao.upsertMemory(memory.toEntity())
        }
    }

    suspend fun mergeCloudSessions(cloudSessions: List<ChatSession>) {
        cloudSessions.forEach { session ->
            val local = dao.getSessionById(session.id)
            if (local == null || session.updatedAtMillis > local.updatedAtMillis) {
                dao.upsertSession(session.toEntity())
                cloudSync.fetchMessagesForSession(session.id).getOrNull()?.forEach { msg ->
                    dao.upsertMessage(msg.toEntity())
                }
            }
        }
    }

    private fun ChatSessionEntity.toDomain() = ChatSession(
        id = id,
        title = title,
        provider = provider,
        lastMessagePreview = lastMessagePreview,
        messageCount = messageCount,
        pinned = pinned,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    private fun ChatSession.toEntity() = ChatSessionEntity(
        id = id,
        title = title,
        provider = provider,
        lastMessagePreview = lastMessagePreview,
        messageCount = messageCount,
        pinned = pinned,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    private fun ChatMessageEntity.toDomain() = ChatMessage(
        id = id,
        sessionId = sessionId,
        role = ChatRole.fromValue(role),
        content = content,
        provider = provider,
        imageUri = imageUri,
        sources = deserializeSources(sourcesSerialized),
        createdAtMillis = createdAtMillis,
        isError = isError
    )

    private fun ChatMessage.toEntity() = ChatMessageEntity(
        id = id,
        sessionId = sessionId,
        role = role.value,
        content = content,
        provider = provider,
        imageUri = imageUri,
        sourcesSerialized = serializeSources(sources),
        createdAtMillis = createdAtMillis,
        isError = isError
    )

    private fun SmartMemoryEntity.toDomain() = SmartMemory(
        id = id,
        category = MemoryCategory.fromId(category),
        content = content,
        approved = approved,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    private fun SmartMemory.toEntity() = SmartMemoryEntity(
        id = id,
        category = category.id,
        content = content,
        approved = approved,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    private fun serializeSources(sources: List<WebSource>): String {
        if (sources.isEmpty()) return ""
        val array = JSONArray()
        sources.forEach { src ->
            array.put(
                JSONObject().apply {
                    put("title", src.title)
                    put("url", src.url)
                    put("snippet", src.snippet)
                }
            )
        }
        return array.toString()
    }

    private fun deserializeSources(raw: String): List<WebSource> {
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { idx ->
                val obj = array.optJSONObject(idx) ?: return@mapNotNull null
                WebSource(
                    title = obj.optString("title", ""),
                    url = obj.optString("url", ""),
                    snippet = obj.optString("snippet", "")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
