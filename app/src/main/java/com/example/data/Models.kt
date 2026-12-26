package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class FocusMode {
    FOCUS, POMODORO, STRICT, STOPWATCH;

    companion object {
        fun safeValueOf(raw: String?): FocusMode =
            entries.firstOrNull { it.name == raw } ?: FOCUS
    }
}

enum class SessionStatus {
    ACTIVE, COMPLETED, CANCELLED;

    companion object {
        fun safeValueOf(raw: String?): SessionStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

enum class BlockMode {
    SOFT_PAUSE, STRICT;

    companion object {
        fun safeValueOf(raw: String?): BlockMode =
            entries.firstOrNull { it.name == raw } ?: SOFT_PAUSE
    }
}

enum class RoomVisibility {
    PUBLIC, PRIVATE;

    companion object {
        fun safeValueOf(raw: String?): RoomVisibility =
            entries.firstOrNull { it.name == raw } ?: PUBLIC
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Focus Seeker",
    val photoUrl: String? = null,
    val language: String = "en",
    val dailyGoalMinutes: Long = 120L,
    val currentStreak: Long = 0L,
    val longestStreak: Long = 0L,
    val totalFocusMinutes: Long = 0L,
    val strictModeDefault: Boolean = false,
    val lastFocusDate: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FocusSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val subject: String = "Deep Work",
    val mode: String = FocusMode.FOCUS.name,
    val plannedMinutes: Long = 25L,
    val completedMinutes: Long = 0L,
    val status: String = SessionStatus.ACTIVE.name,
    val distractionsBlocked: Long = 0L,
    @ServerTimestamp val startedAt: Timestamp? = null,
    val endedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppRule(
    @DocumentId val id: String = "",
    val userId: String = "",
    val packageName: String = "",
    val appLabel: String = "",
    val dailyLimitMinutes: Long = 20L,
    val blockMode: String = BlockMode.SOFT_PAUSE.name,
    val blockShorts: Boolean = true,
    val ruleEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DailyStat(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val focusMinutes: Long = 0L,
    val sessionsCompleted: Long = 0L,
    val distractionsBlocked: Long = 0L,
    val screenTimeMinutes: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CoachMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user",
    val content: String = "",
    val language: String = "en",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StudyRoom(
    @DocumentId val id: String = "",
    val title: String = "",
    val subject: String = "",
    val inviteCode: String = "",
    val hostUid: String = "",
    val visibility: String = RoomVisibility.PUBLIC.name,
    val roomActive: Boolean = true,
    val memberUids: List<String> = emptyList(),
    val memberCount: Long = 1L,
    val sessionEndAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomInvite(
    @DocumentId val id: String = "",
    val roomId: String = "",
    val hostUid: String = "",
    val title: String = "",
    val subject: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomMember(
    @DocumentId val id: String = "",
    val memberUid: String = "",
    val displayName: String = "Student",
    val status: String = "FOCUSING",
    val activeSubject: String = "Deep Work",
    val todayFocusMinutes: Long = 0L,
    val streakCount: Long = 0L,
    val roomVisibility: String = RoomVisibility.PUBLIC.name,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val lastPulseAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomPulse(
    @DocumentId val id: String = "",
    val roomId: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val message: String = "",
    val roomVisibility: String = RoomVisibility.PUBLIC.name,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class StudyBlueprint(
    val title: String,
    val summary: String,
    val recommendedMinutes: Int,
    val subject: String,
    val steps: List<String>
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface CoachUiState {
    data object Idle : CoachUiState
    data object Loading : CoachUiState
    data class Streaming(val text: String) : CoachUiState
    data class Success(val text: String) : CoachUiState
    data class BlueprintReady(val blueprint: StudyBlueprint) : CoachUiState
    data class Error(val message: String) : CoachUiState
}
