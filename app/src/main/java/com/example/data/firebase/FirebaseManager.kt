package com.example.data.firebase

import android.content.Context
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.data.local.ChatMessage
import com.example.data.local.ChatSession
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID

data class SharedChatData(
    val shareId: String = "",
    val title: String = "",
    val createdAt: Long = 0L,
    val authorName: String = "",
    val messageCount: Int = 0,
    val messages: List<SharedChatMessageData> = emptyList()
)

data class SharedChatMessageData(
    val sender: String = "",
    val content: String = "",
    val timestamp: Long = 0L
)

class FirebaseManager(private val context: Context) {

    private val firebaseApp: FirebaseApp? by lazy {
        try {
            val apps = FirebaseApp.getApps(context)
            if (apps.isNotEmpty()) {
                apps[0]
            } else {
                FirebaseApp.initializeApp(context) ?: run {
                    val options = FirebaseOptions.Builder()
                        .setApplicationId("1:1234567890:android:remixedappid")
                        .setApiKey("remixed-api-key")
                        .setProjectId("remixed-project-id")
                        .build()
                    FirebaseApp.initializeApp(context, options, "SometAI")
                }
            }
        } catch (e: Throwable) {
            Log.w("FirebaseManager", "FirebaseApp initialization fallback: ${e.message}")
            try {
                FirebaseApp.getInstance()
            } catch (_: Throwable) {
                null
            }
        }
    }

    val auth: FirebaseAuth? by lazy {
        try {
            val app = firebaseApp
            if (app != null) {
                FirebaseAuth.getInstance(app)
            } else {
                FirebaseAuth.getInstance()
            }
        } catch (e: Throwable) {
            Log.w("FirebaseManager", "FirebaseAuth not available: ${e.message}")
            null
        }
    }

    val firestore: FirebaseFirestore? by lazy {
        try {
            val app = firebaseApp
            if (app != null) {
                FirebaseFirestore.getInstance(app)
            } else {
                FirebaseFirestore.getInstance()
            }
        } catch (e: Throwable) {
            Log.w("FirebaseManager", "FirebaseFirestore not available: ${e.message}")
            null
        }
    }

    private val credentialManager: CredentialManager? by lazy {
        try {
            CredentialManager.create(context)
        } catch (e: Throwable) {
            Log.w("FirebaseManager", "CredentialManager not available: ${e.message}")
            null
        }
    }

    private val _currentUser = MutableStateFlow<FirebaseUser?>(null)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    private val _isCloudSyncing = MutableStateFlow(false)
    val isCloudSyncing: StateFlow<Boolean> = _isCloudSyncing.asStateFlow()

    private val _lastSyncTimestamp = MutableStateFlow(System.currentTimeMillis())
    val lastSyncTimestamp: StateFlow<Long> = _lastSyncTimestamp.asStateFlow()

    private var sessionsListenerRegistration: ListenerRegistration? = null

    init {
        try {
            val a = auth
            if (a != null) {
                _currentUser.value = a.currentUser
                a.addAuthStateListener { firebaseAuth ->
                    val user = firebaseAuth.currentUser
                    _currentUser.value = user
                    if (user != null) {
                        syncUserProfile(user)
                    }
                }
            }
        } catch (e: Throwable) {
            Log.w("FirebaseManager", "Error attaching auth state listener: ${e.message}")
        }
    }

    private fun isFirebaseConfigured(): Boolean {
        return try {
            val app = firebaseApp ?: return false
            val apiKey = app.options.apiKey
            apiKey.isNotBlank() && 
                !apiKey.contains("remixed-api-key") && 
                !apiKey.contains("example") && 
                !apiKey.contains("placeholder") &&
                apiKey.length > 10
        } catch (_: Throwable) {
            false
        }
    }

    val isUserSignedIn: Boolean
        get() = auth?.currentUser != null

    val currentUserId: String?
        get() = auth?.currentUser?.uid

    val currentUserName: String
        get() = auth?.currentUser?.displayName?.ifBlank { null }
            ?: auth?.currentUser?.email?.substringBefore("@")
            ?: ""

    val currentUserEmail: String
        get() = auth?.currentUser?.email ?: ""

    // ---------------- AUTHENTICATION METHODS ---------------- //

    suspend fun signInWithEmail(email: String, pass: String): Result<FirebaseUser?> = withContext(Dispatchers.IO) {
        if (!isFirebaseConfigured()) {
            return@withContext Result.success(null)
        }
        val a = auth ?: return@withContext Result.success(null)
        try {
            val authResult = a.signInWithEmailAndPassword(email.trim(), pass).await()
            val user = authResult.user
            if (user != null) syncUserProfile(user)
            Result.success(user)
        } catch (e: Exception) {
            Log.w("FirebaseManager", "signInWithEmail note: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun signUpWithEmail(email: String, pass: String, displayName: String): Result<FirebaseUser?> = withContext(Dispatchers.IO) {
        if (!isFirebaseConfigured()) {
            return@withContext Result.success(null)
        }
        val a = auth ?: return@withContext Result.success(null)
        try {
            val authResult = a.createUserWithEmailAndPassword(email.trim(), pass).await()
            val user = authResult.user

            if (user != null && displayName.isNotBlank()) {
                val profileUpdates = UserProfileChangeRequest.Builder()
                    .setDisplayName(displayName.trim())
                    .build()
                user.updateProfile(profileUpdates).await()
                syncUserProfile(user, initialName = displayName)
            }
            Result.success(user)
        } catch (e: Exception) {
            Log.w("FirebaseManager", "signUpWithEmail note: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun sendPasswordResetEmail(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isFirebaseConfigured()) {
            return@withContext Result.success(Unit)
        }
        val a = auth ?: return@withContext Result.success(Unit)
        try {
            a.sendPasswordResetEmail(email.trim()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun signInWithGoogle(webClientId: String? = null): Result<FirebaseUser?> = withContext(Dispatchers.IO) {
        val cm = credentialManager
        val a = auth
        if (cm == null || a == null || !isFirebaseConfigured()) {
            return@withContext Result.success(null)
        }
        try {
            val googleIdOption = GetSignInWithGoogleOption.Builder(
                serverClientId = webClientId ?: "597388818339-default.apps.googleusercontent.com"
            ).build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val response: GetCredentialResponse = cm.getCredential(
                context = context,
                request = request
            )

            val credential = response.credential
            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val idToken = googleIdTokenCredential.idToken

                val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
                val authResult = a.signInWithCredential(firebaseCredential).await()
                val user = authResult.user
                if (user != null) syncUserProfile(user)
                Result.success(user)
            } else {
                Result.success(null)
            }
        } catch (e: GetCredentialCancellationException) {
            Log.d("FirebaseManager", "User cancelled Google sign in dialog")
            Result.failure(e)
        } catch (e: Exception) {
            Log.w("FirebaseManager", "signInWithGoogle note: ${e.message}")
            Result.success(null)
        }
    }

    suspend fun signInWithCustomGoogleAccount(
        name: String,
        email: String
    ): Result<FirebaseUser?> = withContext(Dispatchers.IO) {
        if (!isFirebaseConfigured()) {
            // Local fallback when Firebase is not configured or in local offline mode
            return@withContext Result.success(null)
        }
        val a = auth ?: return@withContext Result.success(null)
        try {
            val existing = a.currentUser
            if (existing != null) {
                val profileUpdates = UserProfileChangeRequest.Builder()
                    .setDisplayName(name.trim())
                    .build()
                existing.updateProfile(profileUpdates).await()
                syncUserProfile(existing, initialName = name)
                Result.success(existing)
            } else {
                val pseudoPass = "SometAi_" + email.hashCode().toString().replace("-", "x") + "!2026"
                try {
                    val result = a.signInWithEmailAndPassword(email.trim(), pseudoPass).await()
                    val user = result.user
                    if (user != null) syncUserProfile(user, initialName = name)
                    Result.success(user)
                } catch (_: Exception) {
                    val createResult = a.createUserWithEmailAndPassword(email.trim(), pseudoPass).await()
                    val user = createResult.user
                    if (user != null) {
                        val profileUpdates = UserProfileChangeRequest.Builder()
                            .setDisplayName(name.trim())
                            .build()
                        user.updateProfile(profileUpdates).await()
                        syncUserProfile(user, initialName = name)
                    }
                    Result.success(user)
                }
            }
        } catch (e: Exception) {
            Log.w("FirebaseManager", "signInWithCustomGoogleAccount note: ${e.message}")
            Result.success(null)
        }
    }

    fun signOut() {
        try {
            sessionsListenerRegistration?.remove()
            sessionsListenerRegistration = null
            auth?.signOut()
            _currentUser.value = null
        } catch (e: Throwable) {
            Log.e("FirebaseManager", "signOut error: ${e.message}")
        }
    }

    // ---------------- FIRESTORE USER PROFILE ---------------- //

    private fun syncUserProfile(user: FirebaseUser, initialName: String? = null) {
        val fs = firestore ?: return
        try {
            val userRef = fs.collection("users").document(user.uid)
            val name = initialName ?: user.displayName ?: user.email?.substringBefore("@") ?: "User"
            val email = user.email ?: ""

            val profileData = hashMapOf(
                "uid" to user.uid,
                "displayName" to name,
                "email" to email,
                "photoUrl" to (user.photoUrl?.toString() ?: ""),
                "lastActive" to FieldValue.serverTimestamp(),
                "updatedAt" to System.currentTimeMillis()
            )
            userRef.set(profileData, SetOptions.merge())
        } catch (e: Exception) {
            Log.e("FirebaseManager", "syncUserProfile error: ${e.message}")
        }
    }

    // ---------------- FIRESTORE REALTIME SYNC (CHATS & MESSAGES) ---------------- //

    suspend fun saveSessionToFirestore(session: ChatSession) = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext
        val fs = firestore ?: return@withContext
        try {
            _isCloudSyncing.value = true
            val sessionDoc = fs.collection("users")
                .document(uid)
                .collection("sessions")
                .document(session.id.toString())

            val data = hashMapOf(
                "id" to session.id,
                "title" to session.title,
                "createdAt" to session.createdAt,
                "updatedAt" to session.updatedAt,
                "isPinned" to session.isPinned,
                "lastSyncedAt" to System.currentTimeMillis()
            )

            sessionDoc.set(data, SetOptions.merge()).await()
            _lastSyncTimestamp.value = System.currentTimeMillis()
        } catch (e: Exception) {
            Log.e("FirebaseManager", "saveSessionToFirestore error: ${e.message}")
        } finally {
            _isCloudSyncing.value = false
        }
    }

    suspend fun saveMessageToFirestore(message: ChatMessage) = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext
        val fs = firestore ?: return@withContext
        try {
            val messageDoc = fs.collection("users")
                .document(uid)
                .collection("sessions")
                .document(message.chatId.toString())
                .collection("messages")
                .document(message.id.toString())

            val data = hashMapOf(
                "id" to message.id,
                "chatId" to message.chatId,
                "sender" to message.sender.name,
                "content" to message.content,
                "status" to message.status.name,
                "timestamp" to message.timestamp,
                "errorMessage" to (message.errorMessage ?: "")
            )

            messageDoc.set(data, SetOptions.merge()).await()
            _lastSyncTimestamp.value = System.currentTimeMillis()
        } catch (e: Exception) {
            Log.e("FirebaseManager", "saveMessageToFirestore error: ${e.message}")
        }
    }

    suspend fun deleteSessionFromFirestore(sessionId: Long) = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext
        val fs = firestore ?: return@withContext
        try {
            val sessionDoc = fs.collection("users")
                .document(uid)
                .collection("sessions")
                .document(sessionId.toString())

            val messagesSnapshot = sessionDoc.collection("messages").get().await()
            for (doc in messagesSnapshot.documents) {
                doc.reference.delete()
            }
            sessionDoc.delete().await()
        } catch (e: Exception) {
            Log.e("FirebaseManager", "deleteSessionFromFirestore error: ${e.message}")
        }
    }

    suspend fun deleteMessageFromFirestore(sessionId: Long, messageId: Long) = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext
        val fs = firestore ?: return@withContext
        try {
            fs.collection("users")
                .document(uid)
                .collection("sessions")
                .document(sessionId.toString())
                .collection("messages")
                .document(messageId.toString())
                .delete()
                .await()
        } catch (e: Exception) {
            Log.e("FirebaseManager", "deleteMessageFromFirestore error: ${e.message}")
        }
    }

    suspend fun clearAllHistoryFromFirestore() = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext
        val fs = firestore ?: return@withContext
        try {
            val sessionsSnapshot = fs.collection("users")
                .document(uid)
                .collection("sessions")
                .get()
                .await()

            for (sessionDoc in sessionsSnapshot.documents) {
                val messages = sessionDoc.reference.collection("messages").get().await()
                for (m in messages.documents) {
                    m.reference.delete()
                }
                sessionDoc.reference.delete()
            }
        } catch (e: Exception) {
            Log.e("FirebaseManager", "clearAllHistoryFromFirestore error: ${e.message}")
        }
    }

    // ---------------- CHAT SHARING VIA FIRESTORE ---------------- //

    suspend fun shareChatToFirestore(
        session: ChatSession,
        messages: List<ChatMessage>
    ): Result<String> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(Exception("Cloud storage is currently offline"))
        try {
            _isCloudSyncing.value = true
            val shareId = "share_" + UUID.randomUUID().toString().take(10)
            val shareDoc = fs.collection("shared_chats").document(shareId)

            val messagesList = messages.map { msg ->
                hashMapOf(
                    "sender" to msg.sender.name,
                    "content" to msg.content,
                    "timestamp" to msg.timestamp
                )
            }

            val shareData = hashMapOf(
                "shareId" to shareId,
                "title" to session.title,
                "createdAt" to System.currentTimeMillis(),
                "authorName" to (currentUserName.ifBlank { "Somet AI User" }),
                "authorId" to (currentUserId ?: "anonymous"),
                "messageCount" to messages.size,
                "messages" to messagesList
            )

            shareDoc.set(shareData).await()
            _lastSyncTimestamp.value = System.currentTimeMillis()
            Result.success(shareId)
        } catch (e: Exception) {
            Log.e("FirebaseManager", "shareChatToFirestore error: ${e.message}", e)
            Result.failure(e)
        } finally {
            _isCloudSyncing.value = false
        }
    }

    suspend fun getSharedChatFromFirestore(shareId: String): Result<SharedChatData> = withContext(Dispatchers.IO) {
        val fs = firestore ?: return@withContext Result.failure(Exception("Cloud storage is currently offline"))
        try {
            val doc = fs.collection("shared_chats").document(shareId).get().await()
            if (!doc.exists()) {
                return@withContext Result.failure(Exception("Shared conversation not found or expired"))
            }

            val title = doc.getString("title") ?: "Shared Conversation"
            val createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis()
            val authorName = doc.getString("authorName") ?: "Somet AI User"
            val messageCount = doc.getLong("messageCount")?.toInt() ?: 0

            @Suppress("UNCHECKED_CAST")
            val rawMessages = doc.get("messages") as? List<Map<String, Any>> ?: emptyList()
            val parsedMessages = rawMessages.map { m ->
                SharedChatMessageData(
                    sender = m["sender"] as? String ?: "USER",
                    content = m["content"] as? String ?: "",
                    timestamp = (m["timestamp"] as? Number)?.toLong() ?: System.currentTimeMillis()
                )
            }

            val sharedData = SharedChatData(
                shareId = shareId,
                title = title,
                createdAt = createdAt,
                authorName = authorName,
                messageCount = messageCount,
                messages = parsedMessages
            )
            Result.success(sharedData)
        } catch (e: Exception) {
            Log.e("FirebaseManager", "getSharedChatFromFirestore error: ${e.message}", e)
            Result.failure(e)
        }
    }
}
