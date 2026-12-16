package com.example.data.cloud

import android.content.Context
import com.example.domain.ChatMessage
import com.example.domain.ChatRole
import com.example.domain.ChatSession
import com.example.domain.MemoryCategory
import com.example.domain.SmartMemory
import com.example.domain.WebSource
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CloudSyncRepository(
    private val dbProvider: () -> FirebaseFirestore?,
    private val authProvider: () -> FirebaseAuth? = { runCatching { Firebase.auth }.getOrNull() }
) {
    constructor(db: FirebaseFirestore, auth: FirebaseAuth = Firebase.auth) : this(
        dbProvider = { db },
        authProvider = { auth }
    )

    constructor(context: Context) : this(
        dbProvider = {
            val appContext = context.applicationContext
            runCatching {
                if (FirebaseApp.getApps(appContext).isEmpty()) {
                    null
                } else {
                    val resId = appContext.resources.getIdentifier(
                        "firestore_database_id",
                        "string",
                        appContext.packageName
                    )
                    val dbId = if (resId != 0) appContext.getString(resId).trim() else ""
                    if (dbId.isNotEmpty()) FirebaseFirestore.getInstance(dbId) else FirebaseFirestore.getInstance()
                }
            }.getOrNull()
        },
        authProvider = { runCatching { Firebase.auth }.getOrNull() }
    )

    private fun requireFirestore(): FirebaseFirestore {
        return dbProvider()
            ?: throw IllegalStateException("Firebase is not initialized in this build.")
    }

    private fun requireUserId(): String {
        return authProvider()?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing cloud sync.")
    }

    suspend fun upsertUserProfile(
        displayName: String,
        preferredLanguage: String,
        aiProvider: String
    ): Result<Unit> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val safeName = displayName.trim().ifBlank { "Nova User" }.take(100)
            val safeLang = if (preferredLanguage in listOf("auto", "en", "hi")) preferredLanguage else "auto"
            val safeProvider = if (aiProvider in listOf("gemini", "openai", "claude", "proxy")) aiProvider else "gemini"
            val docRef = requireFirestore().collection("users").document(uid)
            path = docRef.path
            val snapshot = docRef.get().await()
            if (snapshot.exists()) {
                docRef.update(
                    mapOf(
                        "displayName" to safeName,
                        "preferredLanguage" to safeLang,
                        "aiProvider" to safeProvider,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "preferredLanguage" to safeLang,
                        "aiProvider" to safeProvider,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeSessions(userId: String): Flow<List<ChatSession>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/sessions"
        emitAll(
            requireFirestore().collection("users").document(uid).collection("sessions")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatSessionDto::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { dto ->
                        ChatSession(
                            id = dto.id,
                            title = dto.title,
                            provider = dto.provider,
                            lastMessagePreview = dto.lastMessagePreview,
                            messageCount = dto.messageCount.toInt(),
                            pinned = dto.pinned,
                            createdAtMillis = dto.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                            updatedAtMillis = dto.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                        )
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && authProvider()?.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMemories(userId: String): Flow<List<SmartMemory>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "users/$uid/memories"
        emitAll(
            requireFirestore().collection("users").document(uid).collection("memories")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SmartMemoryDto::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { dto ->
                        SmartMemory(
                            id = dto.id,
                            category = MemoryCategory.fromId(dto.category),
                            content = dto.content,
                            approved = dto.approved,
                            createdAtMillis = dto.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                            updatedAtMillis = dto.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                        )
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && authProvider()?.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun syncSession(session: ChatSession): Result<Unit> {
        var path = "users/unauthenticated/sessions/${session.id}"
        return try {
            val uid = requireUserId()
            val safeId = session.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
            val docRef = requireFirestore().collection("users").document(uid).collection("sessions").document(safeId)
            path = docRef.path
            val exists = docRef.get().await().exists()
            val safeTitle = session.title.trim().ifBlank { "New Chat" }.take(120)
            val safeProvider = session.provider.trim().ifBlank { "gemini" }.take(40)
            val safePreview = session.lastMessagePreview.trim().take(300)
            val safeCount = session.messageCount.coerceIn(0, 10000)

            if (exists) {
                docRef.update(
                    mapOf(
                        "title" to safeTitle,
                        "provider" to safeProvider,
                        "lastMessagePreview" to safePreview,
                        "messageCount" to safeCount,
                        "pinned" to session.pinned,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "title" to safeTitle,
                        "provider" to safeProvider,
                        "lastMessagePreview" to safePreview,
                        "messageCount" to safeCount,
                        "pinned" to session.pinned,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun syncMessage(message: ChatMessage): Result<Unit> {
        var path = "users/unauthenticated/sessions/${message.sessionId}/messages/${message.id}"
        return try {
            val uid = requireUserId()
            val safeSessionId = message.sessionId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
            val safeMessageId = message.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
            val docRef = requireFirestore().collection("users").document(uid)
                .collection("sessions").document(safeSessionId)
                .collection("messages").document(safeMessageId)
            path = docRef.path

            val safeRole = when (message.role) {
                ChatRole.USER -> "user"
                ChatRole.ASSISTANT -> "assistant"
                ChatRole.SYSTEM -> "system"
            }
            val safeContent = message.content.trim().ifBlank { "(empty)" }.take(30000)
            val safeProvider = message.provider.trim().take(40)
            val sourceUrls = message.sources.take(10).mapNotNull { source ->
                source.url.takeIf { it.isNotBlank() }?.take(300)
            }

            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "sessionId" to safeSessionId,
                "role" to safeRole,
                "content" to safeContent,
                "provider" to safeProvider,
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (sourceUrls.isNotEmpty()) {
                payload["sources"] = sourceUrls
            }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun fetchMessagesForSession(sessionId: String): Result<List<ChatMessage>> {
        var path = "users/unauthenticated/sessions/$sessionId/messages"
        return try {
            val uid = requireUserId()
            val safeSessionId = sessionId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
            val colRef = requireFirestore().collection("users").document(uid)
                .collection("sessions").document(safeSessionId)
                .collection("messages")
            path = colRef.path
            val snapshot = colRef.get().await()
            val list = snapshot.toObjects(
                ChatMessageDto::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).map { dto ->
                ChatMessage(
                    id = dto.id,
                    sessionId = dto.sessionId,
                    role = ChatRole.fromValue(dto.role),
                    content = dto.content,
                    provider = dto.provider,
                    sources = dto.sources.orEmpty().map { url -> WebSource(title = url, url = url) },
                    createdAtMillis = dto.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                )
            }.sortedBy { it.createdAtMillis }
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSession(sessionId: String): Result<Unit> {
        var path = "users/unauthenticated/sessions/$sessionId"
        return try {
            val uid = requireUserId()
            val safeId = sessionId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
            val docRef = requireFirestore().collection("users").document(uid).collection("sessions").document(safeId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun syncMemory(memory: SmartMemory): Result<Unit> {
        var path = "users/unauthenticated/memories/${memory.id}"
        return try {
            val uid = requireUserId()
            val safeId = memory.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
            val docRef = requireFirestore().collection("users").document(uid).collection("memories").document(safeId)
            path = docRef.path
            val exists = docRef.get().await().exists()
            val safeContent = memory.content.trim().ifBlank { "Memory" }.take(500)
            if (exists) {
                docRef.update(
                    mapOf(
                        "category" to memory.category.id,
                        "content" to safeContent,
                        "approved" to memory.approved,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "category" to memory.category.id,
                        "content" to safeContent,
                        "approved" to memory.approved,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(memoryId: String): Result<Unit> {
        var path = "users/unauthenticated/memories/$memoryId"
        return try {
            val uid = requireUserId()
            val safeId = memoryId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
            val docRef = requireFirestore().collection("users").document(uid).collection("memories").document(safeId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
