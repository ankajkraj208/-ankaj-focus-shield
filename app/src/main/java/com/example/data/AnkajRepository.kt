package com.example.data

import android.content.Context
import com.example.R
import com.example.i18n.AppLanguage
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class AnkajRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun yesterdayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() - 86_400_000L))

    private fun sanitizeRuleId(packageName: String): String =
        packageName.replace(Regex("[^a-zA-Z0-9_\\-\\.]"), "_").take(120)

    private fun <T> Flow<T>.logFirestoreErrors(
        uid: String,
        operation: OperationType,
        path: String
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(ex, operation, path)
        }
        throw error
    }

    // --- User Profile ---

    fun observeProfile(uid: String): Flow<UserProfile?> = flow {
        require(uid.isNotBlank()) { "UID must not be blank" }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logFirestoreErrors(uid, OperationType.GET, path)
        )
    }

    suspend fun ensureProfileExists(displayName: String?, photoUrl: String?, language: AppLanguage): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val safeName = (displayName?.takeIf { it.isNotBlank() } ?: "Focus Seeker").take(60)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "photoUrl" to photoUrl?.take(500),
                    "language" to language.code,
                    "dailyGoalMinutes" to 120L,
                    "currentStreak" to 0L,
                    "longestStreak" to 0L,
                    "totalFocusMinutes" to 0L,
                    "strictModeDefault" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
                seedDefaultAppRules(uid)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePreferences(
        language: AppLanguage? = null,
        dailyGoalMinutes: Long? = null,
        strictModeDefault: Boolean? = null
    ): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (language != null) updates["language"] = language.code
            if (dailyGoalMinutes != null) updates["dailyGoalMinutes"] = dailyGoalMinutes.coerceIn(10L, 720L)
            if (strictModeDefault != null) updates["strictModeDefault"] = strictModeDefault
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Focus Sessions & Daily Stats ---

    fun observeRecentSessions(uid: String): Flow<List<FocusSession>> = flow {
        val path = "users/$uid/sessions"
        emitAll(
            db.collection("users").document(uid).collection("sessions")
                .orderBy("startedAt", Query.Direction.DESCENDING)
                .limit(25)
                .snapshots()
                .map { snap -> snap.toObjects(FocusSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeDailyStats(uid: String): Flow<List<DailyStat>> = flow {
        val path = "users/$uid/dailyStats"
        emitAll(
            db.collection("users").document(uid).collection("dailyStats")
                .orderBy("dateKey", Query.Direction.DESCENDING)
                .limit(14)
                .snapshots()
                .map { snap -> snap.toObjects(DailyStat::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun recordCompletedSession(
        subject: String,
        mode: FocusMode,
        plannedMinutes: Int,
        completedMinutes: Int,
        distractionsBlocked: Int,
        screenTimeMinutesToday: Int
    ): Result<Unit> {
        var path = "users/unknown/sessions"
        return try {
            val uid = requireUserId()
            val safeSubject = subject.trim().ifBlank { "Deep Work" }.take(40)
            val safePlanned = plannedMinutes.coerceIn(0, 480).toLong()
            val safeCompleted = completedMinutes.coerceIn(1, 480).toLong()
            val safeBlocked = distractionsBlocked.coerceIn(0, 10000).toLong()
            val dateKey = todayKey()

            val sessionRef = db.collection("users").document(uid).collection("sessions").document()
            path = sessionRef.path
            val sessionPayload = mapOf(
                "userId" to uid,
                "subject" to safeSubject,
                "mode" to mode.name,
                "plannedMinutes" to safePlanned,
                "completedMinutes" to safeCompleted,
                "status" to SessionStatus.COMPLETED.name,
                "distractionsBlocked" to safeBlocked,
                "startedAt" to FieldValue.serverTimestamp(),
                "endedAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            sessionRef.set(sessionPayload).await()

            // Update DailyStat
            val statRef = db.collection("users").document(uid).collection("dailyStats").document(dateKey)
            val statSnap = statRef.get().await()
            if (!statSnap.exists()) {
                statRef.set(
                    mapOf(
                        "userId" to uid,
                        "dateKey" to dateKey,
                        "focusMinutes" to safeCompleted,
                        "sessionsCompleted" to 1L,
                        "distractionsBlocked" to safeBlocked,
                        "screenTimeMinutes" to screenTimeMinutesToday.coerceIn(0, 1440).toLong(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val prevFocus = statSnap.getLong("focusMinutes") ?: 0L
                val prevSessions = statSnap.getLong("sessionsCompleted") ?: 0L
                val prevBlocked = statSnap.getLong("distractionsBlocked") ?: 0L
                statRef.update(
                    mapOf(
                        "focusMinutes" to (prevFocus + safeCompleted).coerceAtMost(1440L),
                        "sessionsCompleted" to (prevSessions + 1L).coerceAtMost(200L),
                        "distractionsBlocked" to (prevBlocked + safeBlocked).coerceAtMost(10000L),
                        "screenTimeMinutes" to screenTimeMinutesToday.coerceIn(0, 1440).toLong(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // Update UserProfile streak & totals
            val userRef = db.collection("users").document(uid)
            val userSnap = userRef.get().await()
            if (userSnap.exists()) {
                val lastDate = userSnap.getString("lastFocusDate")
                val currStreak = userSnap.getLong("currentStreak") ?: 0L
                val longestStreak = userSnap.getLong("longestStreak") ?: 0L
                val totalMin = userSnap.getLong("totalFocusMinutes") ?: 0L
                val newStreak = when (lastDate) {
                    dateKey -> currStreak.coerceAtLeast(1L)
                    yesterdayKey() -> currStreak + 1L
                    else -> 1L
                }
                userRef.update(
                    mapOf(
                        "currentStreak" to newStreak,
                        "longestStreak" to maxOf(longestStreak, newStreak),
                        "totalFocusMinutes" to (totalMin + safeCompleted).coerceAtMost(10_000_000L),
                        "lastFocusDate" to dateKey,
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

    // --- App Rules & Reels/Shorts Shield ---

    fun observeAppRules(uid: String): Flow<List<AppRule>> = flow {
        val path = "users/$uid/appRules"
        emitAll(
            db.collection("users").document(uid).collection("appRules")
                .snapshots()
                .map { snap -> snap.toObjects(AppRule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    private suspend fun seedDefaultAppRules(uid: String) {
        val defaults = listOf(
            Triple("com.google.android.youtube", "YouTube", 30L),
            Triple("com.instagram.android", "Instagram", 20L),
            Triple("com.snapchat.android", "Snapchat", 15L),
            Triple("com.facebook.katana", "Facebook", 15L)
        )
        for ((pkg, label, limit) in defaults) {
            val ruleRef = db.collection("users").document(uid).collection("appRules").document(sanitizeRuleId(pkg))
            ruleRef.set(
                mapOf(
                    "userId" to uid,
                    "packageName" to pkg,
                    "appLabel" to label,
                    "dailyLimitMinutes" to limit,
                    "blockMode" to BlockMode.SOFT_PAUSE.name,
                    "blockShorts" to true,
                    "ruleEnabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun upsertAppRule(
        packageName: String,
        appLabel: String,
        dailyLimitMinutes: Int,
        blockMode: BlockMode,
        blockShorts: Boolean,
        ruleEnabled: Boolean
    ): Result<Unit> {
        var path = "users/unknown/appRules"
        return try {
            val uid = requireUserId()
            val ruleId = sanitizeRuleId(packageName)
            val docRef = db.collection("users").document(uid).collection("appRules").document(ruleId)
            path = docRef.path
            val snap = docRef.get().await()
            val safeLabel = appLabel.trim().ifBlank { packageName }.take(60)
            val safeLimit = dailyLimitMinutes.coerceIn(5, 600).toLong()
            if (!snap.exists()) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "packageName" to packageName.take(150),
                        "appLabel" to safeLabel,
                        "dailyLimitMinutes" to safeLimit,
                        "blockMode" to blockMode.name,
                        "blockShorts" to blockShorts,
                        "ruleEnabled" to ruleEnabled,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "appLabel" to safeLabel,
                        "dailyLimitMinutes" to safeLimit,
                        "blockMode" to blockMode.name,
                        "blockShorts" to blockShorts,
                        "ruleEnabled" to ruleEnabled,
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

    // --- Coach Messages ---

    fun observeCoachMessages(uid: String): Flow<List<CoachMessage>> = flow {
        val path = "users/$uid/coachMessages"
        emitAll(
            db.collection("users").document(uid).collection("coachMessages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(60)
                .snapshots()
                .map { snap -> snap.toObjects(CoachMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun saveCoachMessage(role: String, content: String, language: AppLanguage): Result<Unit> {
        var path = "users/unknown/coachMessages"
        return try {
            val uid = requireUserId()
            val safeContent = content.trim().take(8000)
            if (safeContent.isEmpty()) return Result.success(Unit)
            val safeRole = if (role == "model") "model" else "user"
            val docRef = db.collection("users").document(uid).collection("coachMessages").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "role" to safeRole,
                    "content" to safeContent,
                    "language" to language.code,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearCoachMessages(): Result<Unit> {
        var path = "users/unknown/coachMessages"
        return try {
            val uid = requireUserId()
            path = "users/$uid/coachMessages"
            val docs = db.collection("users").document(uid).collection("coachMessages").get().await()
            for (doc in docs.documents) {
                doc.reference.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Multiplayer Study Rooms ---

    fun observePublicRooms(uid: String): Flow<List<StudyRoom>> = flow {
        val path = "studyRooms"
        emitAll(
            db.collection("studyRooms")
                .whereEqualTo("visibility", RoomVisibility.PUBLIC.name)
                .snapshots()
                .map { snap -> snap.toObjects(StudyRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeMyRooms(uid: String): Flow<List<StudyRoom>> = flow {
        val path = "studyRooms"
        emitAll(
            db.collection("studyRooms")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap -> snap.toObjects(StudyRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeRoomMembers(uid: String, room: StudyRoom): Flow<List<RoomMember>> = flow {
        val path = "studyRooms/${room.id}/members"
        val base = db.collection("studyRooms").document(room.id).collection("members")
        val query = if (room.visibility == RoomVisibility.PUBLIC.name) {
            base.whereEqualTo("roomVisibility", RoomVisibility.PUBLIC.name)
        } else {
            base.whereArrayContains("memberUids", uid)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(RoomMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.todayFocusMinutes }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    fun observeRoomPulses(uid: String, room: StudyRoom): Flow<List<RoomPulse>> = flow {
        val path = "studyRooms/${room.id}/pulses"
        val base = db.collection("studyRooms").document(room.id).collection("pulses")
        val query = if (room.visibility == RoomVisibility.PUBLIC.name) {
            base.whereEqualTo("roomVisibility", RoomVisibility.PUBLIC.name)
        } else {
            base.whereArrayContains("memberUids", uid)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(RoomPulse::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                        .take(15)
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    private fun generateInviteCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { chars.random() }.joinToString("")
    }

    suspend fun createStudyRoom(
        title: String,
        subject: String,
        visibility: RoomVisibility,
        displayName: String,
        todayFocusMinutes: Long,
        streakCount: Long
    ): Result<StudyRoom> {
        var path = "studyRooms"
        return try {
            val uid = requireUserId()
            val safeTitle = title.trim().ifBlank { "Focus Hall" }.take(50)
            val safeSubject = subject.trim().ifBlank { "Study" }.take(30)
            val code = generateInviteCode()
            val roomId = "room_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            val roomRef = db.collection("studyRooms").document(roomId)
            path = roomRef.path

            val sessionEndAt = Timestamp(Date(System.currentTimeMillis() + 50L * 60_000L))
            val roomPayload = mapOf(
                "title" to safeTitle,
                "subject" to safeSubject,
                "inviteCode" to code,
                "hostUid" to uid,
                "visibility" to visibility.name,
                "roomActive" to true,
                "memberUids" to listOf(uid),
                "memberCount" to 1L,
                "sessionEndAt" to sessionEndAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            roomRef.set(roomPayload).await()

            db.collection("roomInvites").document(code).set(
                mapOf(
                    "roomId" to roomId,
                    "hostUid" to uid,
                    "title" to safeTitle,
                    "subject" to safeSubject,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            roomRef.collection("members").document(uid).set(
                mapOf(
                    "memberUid" to uid,
                    "displayName" to displayName.ifBlank { "Student" }.take(60),
                    "status" to "FOCUSING",
                    "activeSubject" to safeSubject,
                    "todayFocusMinutes" to todayFocusMinutes.coerceIn(0L, 1440L),
                    "streakCount" to streakCount.coerceIn(0L, 36500L),
                    "roomVisibility" to visibility.name,
                    "memberUids" to listOf(uid),
                    "lastPulseAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(
                StudyRoom(
                    id = roomId,
                    title = safeTitle,
                    subject = safeSubject,
                    inviteCode = code,
                    hostUid = uid,
                    visibility = visibility.name,
                    roomActive = true,
                    memberUids = listOf(uid),
                    memberCount = 1L,
                    sessionEndAt = sessionEndAt
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinRoomByCode(
        codeInput: String,
        displayName: String,
        todayFocusMinutes: Long,
        streakCount: Long
    ): Result<StudyRoom> {
        val code = codeInput.trim().uppercase(Locale.US)
        if (!code.matches(Regex("^[A-Z0-9]{6}$"))) {
            return Result.failure(IllegalArgumentException("Enter a valid 6-character code"))
        }
        var path = "roomInvites/$code"
        return try {
            val uid = requireUserId()
            val inviteSnap = db.collection("roomInvites").document(code).get().await()
            if (!inviteSnap.exists()) {
                return Result.failure(IllegalStateException("Invite code not found"))
            }
            val roomId = inviteSnap.getString("roomId")
                ?: return Result.failure(IllegalStateException("Invalid invite record"))
            path = "studyRooms/$roomId"
            val roomRef = db.collection("studyRooms").document(roomId)
            val roomSnap = roomRef.get().await()
            val room = roomSnap.toObject(StudyRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Room unavailable"))
            val updatedMembers = if (uid in room.memberUids) room.memberUids else room.memberUids + uid
            if (uid !in room.memberUids) {
                roomRef.update(
                    mapOf(
                        "memberUids" to updatedMembers,
                        "memberCount" to updatedMembers.size.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            roomRef.collection("members").document(uid).set(
                mapOf(
                    "memberUid" to uid,
                    "displayName" to displayName.ifBlank { "Student" }.take(60),
                    "status" to "FOCUSING",
                    "activeSubject" to room.subject.ifBlank { "Study" }.take(40),
                    "todayFocusMinutes" to todayFocusMinutes.coerceIn(0L, 1440L),
                    "streakCount" to streakCount.coerceIn(0L, 36500L),
                    "roomVisibility" to room.visibility,
                    "memberUids" to updatedMembers,
                    "lastPulseAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(room.copy(memberUids = updatedMembers, memberCount = updatedMembers.size.toLong()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinPublicRoom(
        room: StudyRoom,
        displayName: String,
        todayFocusMinutes: Long,
        streakCount: Long
    ): Result<StudyRoom> {
        var path = "studyRooms/${room.id}"
        return try {
            val uid = requireUserId()
            val roomRef = db.collection("studyRooms").document(room.id)
            val updatedMembers = if (uid in room.memberUids) room.memberUids else room.memberUids + uid
            if (uid !in room.memberUids) {
                roomRef.update(
                    mapOf(
                        "memberUids" to updatedMembers,
                        "memberCount" to updatedMembers.size.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            roomRef.collection("members").document(uid).set(
                mapOf(
                    "memberUid" to uid,
                    "displayName" to displayName.ifBlank { "Student" }.take(60),
                    "status" to "FOCUSING",
                    "activeSubject" to room.subject.ifBlank { "Study" }.take(40),
                    "todayFocusMinutes" to todayFocusMinutes.coerceIn(0L, 1440L),
                    "streakCount" to streakCount.coerceIn(0L, 36500L),
                    "roomVisibility" to room.visibility,
                    "memberUids" to updatedMembers,
                    "lastPulseAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(room.copy(memberUids = updatedMembers, memberCount = updatedMembers.size.toLong()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveStudyRoom(room: StudyRoom): Result<Unit> {
        var path = "studyRooms/${room.id}"
        return try {
            val uid = requireUserId()
            val roomRef = db.collection("studyRooms").document(room.id)
            if (room.hostUid != uid && uid in room.memberUids) {
                val updated = room.memberUids.filter { it != uid }
                roomRef.update(
                    mapOf(
                        "memberUids" to updated,
                        "memberCount" to updated.size.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                roomRef.collection("members").document(uid).delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendRoomPulse(room: StudyRoom, senderName: String, message: String): Result<Unit> {
        var path = "studyRooms/${room.id}/pulses"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("studyRooms").document(room.id).collection("pulses").document()
            path = docRef.path
            docRef.set(
                mapOf(
                    "roomId" to room.id,
                    "senderUid" to uid,
                    "senderName" to senderName.ifBlank { "Student" }.take(60),
                    "message" to message.trim().take(160),
                    "roomVisibility" to room.visibility,
                    "memberUids" to room.memberUids,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }
}
