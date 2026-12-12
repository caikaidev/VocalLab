package im.kaiye.vocalab.data.firestore

import android.content.Context
import im.kaiye.vocalab.R
import im.kaiye.vocalab.core.OperationType
import im.kaiye.vocalab.core.handleFirestoreError
import im.kaiye.vocalab.data.model.PracticeSession
import im.kaiye.vocalab.data.model.TokenUsageResult
import im.kaiye.vocalab.data.model.UsageLog
import im.kaiye.vocalab.data.model.UserSettings
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date

class VocaLabRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("请先使用 Google 账号登录再访问云端数据。")
        }
        return uid
    }

    fun observeUserSettings(): Flow<UserSettings> = flow {
        val uid = requireUserId()
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserSettings::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: UserSettings(userId = uid)
                    } else {
                        UserSettings(userId = uid)
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveUserSettings(settings: UserSettings): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path

            val safeAccent = settings.accentEnum.code
            val safeTts = settings.ttsEngineEnum.code
            val safeCurrency = settings.currencyEnum.code
            val safeRate = settings.usdToCnyRate.coerceIn(0.1, 100.0)
            val safeBudget = settings.monthlyBudgetUsd.coerceIn(0.01, 10000.0)
            val safeIn = settings.inputPricePer1M.coerceIn(0.0, 100.0)
            val safeOut = settings.outputPricePer1M.coerceIn(0.0, 200.0)
            val safeTtsIn = settings.ttsInputPricePer1M.coerceIn(0.0, 100.0)
            val safeTtsOut = settings.ttsOutputPricePer1M.coerceIn(0.0, 200.0)

            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val updatePayload = mapOf(
                    "targetAccent" to safeAccent,
                    "ttsEngine" to safeTts,
                    "currency" to safeCurrency,
                    "usdToCnyRate" to safeRate,
                    "monthlyBudgetUsd" to safeBudget,
                    "inputPricePer1M" to safeIn,
                    "outputPricePer1M" to safeOut,
                    "ttsInputPricePer1M" to safeTtsIn,
                    "ttsOutputPricePer1M" to safeTtsOut,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf(
                    "userId" to uid,
                    "targetAccent" to safeAccent,
                    "ttsEngine" to safeTts,
                    "currency" to safeCurrency,
                    "usdToCnyRate" to safeRate,
                    "monthlyBudgetUsd" to safeBudget,
                    "inputPricePer1M" to safeIn,
                    "outputPricePer1M" to safeOut,
                    "ttsInputPricePer1M" to safeTtsIn,
                    "ttsOutputPricePer1M" to safeTtsOut,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    /** [limitCount] = null streams the full history (used for progress / review statistics). */
    fun observePracticeSessions(limitCount: Long? = 50L): Flow<List<PracticeSession>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/practice_sessions"
        emitAll(
            db.collection("users").document(uid).collection("practice_sessions")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .let { query -> if (limitCount != null) query.limit(limitCount) else query }
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PracticeSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun savePracticeSession(
        mode: String,
        accent: String,
        title: String,
        targetText: String,
        transcript: String,
        overallScore: Int,
        accuracyScore: Int,
        fluencyScore: Int,
        intonationScore: Int,
        rhythmScore: Int,
        summaryFeedback: String,
        weakWords: List<String>,
        sessionId: String = java.util.UUID.randomUUID().toString(),
        ownerId: String? = null
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/practice_sessions"
        return try {
            val uid = requireUserId()
            require(ownerId == null || ownerId == uid) { "练习账号已切换" }
            val docRef = db.collection("users").document(uid)
                .collection("practice_sessions").document(sessionId)
            docPath = docRef.path

            val safeMode = when (mode) {
                "DIALOGUE" -> "DIALOGUE"
                "TYPING" -> "TYPING"
                else -> "ACCENT"
            }
            val safeAccent = if (accent == "UK") "UK" else "US"
            val safeTitle = title.trim().ifBlank { "English Practice" }.take(120)
            val safeTarget = targetText.trim().ifBlank { safeTitle }.take(1000)
            val safeTranscript = transcript.trim().take(1000)
            val safeSummary = summaryFeedback.trim().take(1000)
            val safeWeakWords = weakWords
                .map { it.trim().take(60) }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(15)

            val payload = mapOf(
                "userId" to uid,
                "mode" to safeMode,
                "accent" to safeAccent,
                "title" to safeTitle,
                "targetText" to safeTarget,
                "transcript" to safeTranscript,
                "overallScore" to overallScore.coerceIn(0, 100),
                "accuracyScore" to accuracyScore.coerceIn(0, 100),
                "fluencyScore" to fluencyScore.coerceIn(0, 100),
                "intonationScore" to intonationScore.coerceIn(0, 100),
                "rhythmScore" to rhythmScore.coerceIn(0, 100),
                "summaryFeedback" to safeSummary,
                "weakWords" to safeWeakWords,
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.runTransaction { transaction ->
                val existing = transaction.get(docRef)
                if (!existing.exists()) {
                    transaction.set(docRef, payload)
                } else {
                    // A previous write may have committed before its local acknowledgement.
                    check(matchesSavedPractice(payload, existing.data.orEmpty())) { "已有练习记录与待同步内容不一致" }
                }
                docRef.id
            }.await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePracticeSession(sessionId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/practice_sessions/$sessionId"
        return try {
            val uid = requireUserId()
            require(sessionId.isNotBlank()) { "Session ID must not be blank" }
            val docRef = db.collection("users").document(uid)
                .collection("practice_sessions").document(sessionId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeUsageLogs(limitCount: Long = 200L): Flow<List<UsageLog>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/usage_logs"
        emitAll(
            db.collection("users").document(uid).collection("usage_logs")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limitCount)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UsageLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    /**
     * Month-scoped ledger query for the monthly cost cap: every usage log whose server
     * `createdAt` is at or after [startMillis], with no document-count limit.
     */
    fun observeUsageLogsSince(startMillis: Long): Flow<List<UsageLog>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/usage_logs"
        emitAll(
            db.collection("users").document(uid).collection("usage_logs")
                .whereGreaterThanOrEqualTo("createdAt", Timestamp(Date(startMillis)))
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        UsageLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveUsageLog(usage: TokenUsageResult, logId: String? = null): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/usage_logs"
        return try {
            val uid = requireUserId()
            val logsCollection = db.collection("users").document(uid).collection("usage_logs")
            val docRef = if (!logId.isNullOrBlank()) {
                logsCollection.document(logId)
            } else {
                logsCollection.document()
            }
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "operation" to usage.operation.code,
                "modelName" to usage.modelName.trim().ifBlank { "gemini-4-hydrogen" }.take(80),
                "promptTokens" to usage.promptTokens.coerceIn(0L, 10_000_000L),
                "candidatesTokens" to usage.candidatesTokens.coerceIn(0L, 10_000_000L),
                "thoughtsTokens" to usage.thoughtsTokens.coerceIn(0L, 10_000_000L),
                "totalTokens" to usage.totalTokens.coerceIn(0L, 20_000_000L),
                "audioSeconds" to usage.audioSeconds.coerceIn(0.0, 600.0),
                "costUsd" to usage.costUsd.coerceIn(0.0, 1000.0),
                "label" to usage.label.trim().take(120),
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteUsageLog(logId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/usage_logs/$logId"
        return try {
            val uid = requireUserId()
            require(logId.isNotBlank()) { "Log ID must not be blank" }
            val docRef = db.collection("users").document(uid)
                .collection("usage_logs").document(logId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}

// Firestore returns integral score fields as Long and resolves the server timestamp on commit.
internal fun matchesSavedPractice(expected: Map<String, Any>, saved: Map<String, Any>): Boolean =
    expected.all { (key, value) ->
        when {
            key == "createdAt" -> true
            value is Int -> saved[key] == value.toLong()
            else -> saved[key] == value
        }
    }
