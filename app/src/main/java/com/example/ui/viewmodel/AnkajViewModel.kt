package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AmbientAudioPlayer
import com.example.audio.AmbientSound
import com.example.data.AnkajRepository
import com.example.data.AppRule
import com.example.data.BlockMode
import com.example.data.CoachAiRepository
import com.example.data.CoachMessage
import com.example.data.CoachUiState
import com.example.data.DailyStat
import com.example.data.DeviceUsageSnapshot
import com.example.data.FocusMode
import com.example.data.FocusSession
import com.example.data.InstalledAppInfo
import com.example.data.InstalledAppsRepository
import com.example.data.LanguagePreferences
import com.example.data.RoomMember
import com.example.data.RoomPulse
import com.example.data.RoomVisibility
import com.example.data.StudyRoom
import com.example.data.UsageStatsRepository
import com.example.data.UserProfile
import com.example.i18n.AppLanguage
import com.example.notifications.FocusNotificationHelper
import com.example.shield.ShieldRuleCache
import com.example.shield.UsageGuardService
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "AnkajViewModel"

data class TimerState(
    val mode: FocusMode = FocusMode.POMODORO,
    val subject: String = "Deep Work",
    val plannedMinutes: Int = 25,
    val remainingSeconds: Int = 25 * 60,
    val elapsedSeconds: Int = 0,
    val isRunning: Boolean = false,
    val hasStarted: Boolean = false,
    val shieldArmed: Boolean = true,
    val ambientSound: AmbientSound = AmbientSound.OFF
)

@OptIn(ExperimentalCoroutinesApi::class)
class AnkajViewModel(
    private val appContext: Context,
    private val uid: String,
    private val repository: AnkajRepository,
    private val usageRepo: UsageStatsRepository,
    private val coachAiRepo: CoachAiRepository,
    private val languagePrefs: LanguagePreferences,
    displayName: String?,
    photoUrl: String?
) : ViewModel() {

    private val audioPlayer = AmbientAudioPlayer()
    private val installedAppsRepo = InstalledAppsRepository(appContext)
    private var timerJob: Job? = null
    private var standaloneStrictActive = false

    private val _timerState = MutableStateFlow(TimerState())
    val timerState: StateFlow<TimerState> = _timerState.asStateFlow()

    private val _language = MutableStateFlow(AppLanguage.EN)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _usageSnapshot = MutableStateFlow(usageRepo.loadTodayUsage())
    val usageSnapshot: StateFlow<DeviceUsageSnapshot> = _usageSnapshot.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _activeGoal = MutableStateFlow(ShieldRuleCache.activeGoalText)
    val activeGoal: StateFlow<String> = _activeGoal.asStateFlow()

    val strictModeActive: StateFlow<Boolean> = ShieldRuleCache.strictModeFlow
    val strictEndMs: StateFlow<Long> = ShieldRuleCache.strictEndMsFlow
    val emergencyUntilMs: StateFlow<Long> = ShieldRuleCache.emergencyUntilMsFlow
    val emergencyUsed: StateFlow<Boolean> = ShieldRuleCache.emergencyUsedFlow
    val blockedCount: StateFlow<Int> = ShieldRuleCache.blockedTodayCount

    private val _usageAccessEnabled = MutableStateFlow(usageRepo.hasUsageAccess())
    val usageAccessEnabled: StateFlow<Boolean> = _usageAccessEnabled.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _selectedRoom = MutableStateFlow<StudyRoom?>(null)
    val selectedRoom: StateFlow<StudyRoom?> = _selectedRoom.asStateFlow()

    private val _coachState = MutableStateFlow<CoachUiState>(CoachUiState.Idle)
    val coachState: StateFlow<CoachUiState> = _coachState.asStateFlow()

    private val _roomsBusy = MutableStateFlow(false)
    val roomsBusy: StateFlow<Boolean> = _roomsBusy.asStateFlow()

    private fun <T> Flow<T>.safeState(initial: T): StateFlow<T> =
        this.catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.e(TAG, "Stream error: ${(firestoreError ?: error).message}")
            emit(initial)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), initial)

    val profile: StateFlow<UserProfile?> = repository.observeProfile(uid).safeState(null)
    val sessions: StateFlow<List<FocusSession>> = repository.observeRecentSessions(uid).safeState(emptyList())
    val dailyStats: StateFlow<List<DailyStat>> = repository.observeDailyStats(uid).safeState(emptyList())
    val appRules: StateFlow<List<AppRule>> = repository.observeAppRules(uid).safeState(emptyList())
    val coachMessages: StateFlow<List<CoachMessage>> = repository.observeCoachMessages(uid).safeState(emptyList())
    val publicRooms: StateFlow<List<StudyRoom>> = repository.observePublicRooms(uid).safeState(emptyList())
    val myRooms: StateFlow<List<StudyRoom>> = repository.observeMyRooms(uid).safeState(emptyList())

    val activeRoomMembers: StateFlow<List<RoomMember>> = _selectedRoom
        .flatMapLatest { room ->
            if (room == null) flowOf(emptyList())
            else repository.observeRoomMembers(uid, room)
        }
        .safeState(emptyList())

    val activeRoomPulses: StateFlow<List<RoomPulse>> = _selectedRoom
        .flatMapLatest { room ->
            if (room == null) flowOf(emptyList())
            else repository.observeRoomPulses(uid, room)
        }
        .safeState(emptyList())

    init {
        ShieldRuleCache.init(appContext)
        _activeGoal.value = ShieldRuleCache.activeGoalText
        standaloneStrictActive = ShieldRuleCache.isStrictCurrentlyEffective()

        viewModelScope.launch {
            languagePrefs.languageFlow.collect { lang -> _language.value = lang }
        }
        viewModelScope.launch {
            repository.ensureProfileExists(displayName, photoUrl, _language.value)
        }
        viewModelScope.launch {
            appRules.collect { rules ->
                ShieldRuleCache.updateRules(rules)
                UsageGuardService.sync(appContext)
            }
        }
        viewModelScope.launch {
            refreshInstalledApps()
        }
        viewModelScope.launch {
            profile.collect { prof ->
                if (prof != null) {
                    val profLang = AppLanguage.fromCode(prof.language)
                    if (profLang != _language.value) {
                        _language.value = profLang
                        languagePrefs.setLanguage(profLang)
                    }
                    ShieldRuleCache.updateGoalContext(
                        dailyGoalMin = prof.dailyGoalMinutes.toInt(),
                        streak = prof.currentStreak.toInt()
                    )
                }
            }
        }
        viewModelScope.launch {
            dailyStats.collect { stats ->
                val todayMin = stats.firstOrNull { it.dateKey == repository.todayKey() }?.focusMinutes?.toInt() ?: 0
                ShieldRuleCache.updateGoalContext(todayFocusMin = todayMin)
            }
        }
        ShieldRuleCache.focusShieldArmed = _timerState.value.shieldArmed
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun postMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun refreshDeviceState() {
        _usageSnapshot.value = usageRepo.loadTodayUsage()
        _usageAccessEnabled.value = usageRepo.hasUsageAccess()
        ShieldRuleCache.isStrictLockSessionRunning()
        ShieldRuleCache.isInEmergencyPause()
        UsageGuardService.sync(appContext)
        viewModelScope.launch { refreshInstalledApps() }
    }

    private suspend fun refreshInstalledApps() {
        val list = withContext(Dispatchers.IO) { installedAppsRepo.loadLaunchableApps() }
        _installedApps.value = list
    }

    fun setActiveGoal(text: String) {
        val clean = text.take(120)
        _activeGoal.value = clean
        ShieldRuleCache.updateGoalContext(goalText = clean)
    }

    fun activateStrictLock(durationMinutes: Int) {
        if (ShieldRuleCache.isTimedLockUnexpired() && durationMinutes == 0) {
            _snackbarMessage.value = "Strict Mode is locked until the timer ends."
            return
        }
        standaloneStrictActive = true
        val endMs = if (durationMinutes > 0) {
            System.currentTimeMillis() + durationMinutes * 60_000L
        } else {
            0L // Until turned off manually
        }
        ShieldRuleCache.updateGoalContext(
            goalText = _activeGoal.value,
            subject = _timerState.value.subject
        )
        ShieldRuleCache.focusShieldArmed = true
        ShieldRuleCache.setStrictMode(true, endMs)
        UsageGuardService.sync(appContext)
        _timerState.update { it.copy(shieldArmed = true) }

        val label = if (durationMinutes > 0) "${durationMinutes}m" else "Manual"
        val hasSelectedApps = appRules.value.any { it.ruleEnabled }
        _snackbarMessage.value = when {
            !_usageAccessEnabled.value ->
                "Strict Mode armed ($label). Enable Usage Access in Shield tab to guard apps."
            !hasSelectedApps ->
                "Strict Mode ON ($label). Now select apps below or tap 'Block All'."
            durationMinutes > 0 ->
                "Strict Mode LOCKED for $label — cannot turn off early (2-min emergency pause only)."
            else ->
                "Strict Mode ON ($label) — Focus Guard will remind you with your goal!"
        }
    }

    fun disableStrictLock() {
        if (ShieldRuleCache.isTimedLockUnexpired()) {
            _snackbarMessage.value = "Strict Mode is locked until timer ends. Use 2-min Emergency Pause if urgent."
            return
        }
        standaloneStrictActive = false
        ShieldRuleCache.setStrictMode(false, 0L)
        UsageGuardService.sync(appContext)
        _snackbarMessage.value = "Strict Mode turned off"
    }

    fun startEmergencyPause() {
        if (ShieldRuleCache.isInEmergencyPause()) {
            _snackbarMessage.value = "Emergency pause is already active."
            return
        }
        val started = ShieldRuleCache.startEmergencyPause()
        if (started) {
            UsageGuardService.sync(appContext)
            _snackbarMessage.value = "Emergency pause ON for 2 min — Strict Mode will auto re-lock after 2:00."
        } else {
            _snackbarMessage.value = "Emergency 2-min pause already used for this Strict Mode lock."
        }
    }

    fun endEmergencyPauseEarly() {
        ShieldRuleCache.endEmergencyPauseEarly()
        UsageGuardService.sync(appContext)
        _snackbarMessage.value = "Emergency pause ended — Strict Mode is LOCKED again."
    }

    fun toggleManualAppBlock(app: InstalledAppInfo) {
        val existing = appRules.value.firstOrNull { it.packageName == app.packageName }
        // Prevent unblocking an already-blocked app while a timed Strict Mode lock is active
        if (existing?.ruleEnabled == true && ShieldRuleCache.isTimedLockUnexpired() && !ShieldRuleCache.isInEmergencyPause()) {
            _snackbarMessage.value = "Cannot unblock ${app.appLabel} while Strict Mode is locked. Use 2-min Emergency Pause if urgent."
            return
        }
        viewModelScope.launch {
            if (existing != null) {
                repository.upsertAppRule(
                    packageName = existing.packageName,
                    appLabel = app.appLabel,
                    dailyLimitMinutes = existing.dailyLimitMinutes.toInt(),
                    blockMode = BlockMode.STRICT,
                    blockShorts = existing.blockShorts,
                    ruleEnabled = !existing.ruleEnabled
                )
            } else {
                repository.upsertAppRule(
                    packageName = app.packageName,
                    appLabel = app.appLabel,
                    dailyLimitMinutes = 20,
                    blockMode = BlockMode.STRICT,
                    blockShorts = true,
                    ruleEnabled = true
                )
            }
        }
    }

    fun blockAllCommonDistractions() {
        val installed = _installedApps.value
        val targets = installed.filter { it.isCommonDistraction }
        if (targets.isEmpty()) {
            // Seed core defaults even if emulator has few apps installed
            val fallback = listOf(
                "com.google.android.youtube" to "YouTube",
                "com.instagram.android" to "Instagram",
                "com.facebook.katana" to "Facebook",
                "com.android.chrome" to "Chrome",
                "com.snapchat.android" to "Snapchat"
            )
            viewModelScope.launch {
                for ((pkg, label) in fallback) {
                    repository.upsertAppRule(pkg, label, 20, BlockMode.STRICT, true, true)
                }
                _snackbarMessage.value = "Core distraction apps added to Strict Block list"
            }
            return
        }
        viewModelScope.launch {
            for (app in targets) {
                repository.upsertAppRule(
                    packageName = app.packageName,
                    appLabel = app.appLabel,
                    dailyLimitMinutes = 20,
                    blockMode = BlockMode.STRICT,
                    blockShorts = true,
                    ruleEnabled = true
                )
            }
            _snackbarMessage.value = "${targets.size} distraction apps added to Strict Block list"
        }
    }

    fun setLanguage(lang: AppLanguage) {
        _language.value = lang
        viewModelScope.launch {
            languagePrefs.setLanguage(lang)
            repository.updateProfilePreferences(language = lang)
        }
    }

    fun updatePreferences(dailyGoalMinutes: Long? = null, strictModeDefault: Boolean? = null) {
        viewModelScope.launch {
            if (dailyGoalMinutes != null) {
                ShieldRuleCache.updateGoalContext(dailyGoalMin = dailyGoalMinutes.toInt())
            }
            repository.updateProfilePreferences(
                dailyGoalMinutes = dailyGoalMinutes,
                strictModeDefault = strictModeDefault
            ).onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "Failed to save settings"
            }
        }
    }

    // --- Focus Timer Controls ---

    fun selectMode(mode: FocusMode, durationMinutes: Int? = null) {
        if (_timerState.value.isRunning) return
        val mins = durationMinutes ?: when (mode) {
            FocusMode.FOCUS -> 45
            FocusMode.POMODORO -> 25
            FocusMode.STRICT -> 50
            FocusMode.STOPWATCH -> 0
        }
        _timerState.update {
            it.copy(
                mode = mode,
                plannedMinutes = mins,
                remainingSeconds = mins * 60,
                elapsedSeconds = 0,
                hasStarted = false
            )
        }
    }

    fun adjustPlannedMinutes(minutes: Int) {
        if (_timerState.value.isRunning || _timerState.value.mode == FocusMode.STOPWATCH) return
        val clamped = minutes.coerceIn(5, 180)
        _timerState.update {
            it.copy(plannedMinutes = clamped, remainingSeconds = clamped * 60, elapsedSeconds = 0)
        }
    }

    fun setSubject(subject: String) {
        val clean = subject.take(40)
        _timerState.update { it.copy(subject = clean) }
        ShieldRuleCache.updateGoalContext(subject = clean)
    }

    fun toggleShieldArmed() {
        _timerState.update {
            val next = !it.shieldArmed
            ShieldRuleCache.focusShieldArmed = next
            it.copy(shieldArmed = next)
        }
    }

    fun setAmbientSound(sound: AmbientSound) {
        _timerState.update { it.copy(ambientSound = sound) }
        if (_timerState.value.isRunning) {
            audioPlayer.setSound(sound)
        }
    }

    fun launchBlueprintSession(subject: String, minutes: Int) {
        if (_timerState.value.isRunning) return
        _timerState.update {
            it.copy(
                mode = FocusMode.STRICT,
                subject = subject.take(40),
                plannedMinutes = minutes.coerceIn(5, 180),
                remainingSeconds = minutes.coerceIn(5, 180) * 60,
                elapsedSeconds = 0,
                hasStarted = false
            )
        }
        startTimer()
    }

    fun startTimer() {
        if (_timerState.value.isRunning) return
        val state = _timerState.value
        ShieldRuleCache.focusShieldArmed = state.shieldArmed
        ShieldRuleCache.updateGoalContext(goalText = _activeGoal.value, subject = state.subject)
        if (state.mode == FocusMode.STRICT) {
            val endMs = System.currentTimeMillis() + state.remainingSeconds * 1000L
            ShieldRuleCache.setStrictMode(true, endMs)
            UsageGuardService.sync(appContext)
            if (!_usageAccessEnabled.value) {
                _snackbarMessage.value = "Enable Usage Access in Shield tab so Focus Guard watches blocked apps."
            }
        }
        if (state.ambientSound != AmbientSound.OFF) {
            audioPlayer.setSound(state.ambientSound)
        }
        _timerState.update { it.copy(isRunning = true, hasStarted = true) }

        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val cur = _timerState.value
                if (!cur.isRunning) break
                val newElapsed = cur.elapsedSeconds + 1
                if (cur.mode == FocusMode.STOPWATCH) {
                    _timerState.update { it.copy(elapsedSeconds = newElapsed) }
                    FocusNotificationHelper.showRunningNotification(
                        appContext, cur.subject, formatSeconds(newElapsed)
                    )
                } else {
                    val newRem = (cur.remainingSeconds - 1).coerceAtLeast(0)
                    _timerState.update {
                        it.copy(remainingSeconds = newRem, elapsedSeconds = newElapsed)
                    }
                    FocusNotificationHelper.showRunningNotification(
                        appContext, cur.subject, formatSeconds(newRem)
                    )
                    if (newRem == 0) {
                        completeSessionAndSave(completedText = "Focus session completed!")
                        break
                    }
                }
            }
        }
    }

    fun pauseTimer() {
        timerJob?.cancel()
        audioPlayer.stop()
        if (!standaloneStrictActive && !ShieldRuleCache.isTimedLockUnexpired()) {
            ShieldRuleCache.setStrictMode(false, 0L)
            UsageGuardService.sync(appContext)
        }
        FocusNotificationHelper.dismiss(appContext)
        _timerState.update { it.copy(isRunning = false) }
    }

    fun resetTimer() {
        pauseTimer()
        _timerState.update {
            it.copy(
                remainingSeconds = it.plannedMinutes * 60,
                elapsedSeconds = 0,
                hasStarted = false
            )
        }
    }

    fun completeSessionAndSave(completedText: String) {
        val cur = _timerState.value
        val mins = (cur.elapsedSeconds / 60).coerceAtLeast(1)
        pauseTimer()
        viewModelScope.launch {
            val res = repository.recordCompletedSession(
                subject = cur.subject,
                mode = cur.mode,
                plannedMinutes = cur.plannedMinutes,
                completedMinutes = mins,
                distractionsBlocked = ShieldRuleCache.blockedTodayCount.value,
                screenTimeMinutesToday = _usageSnapshot.value.totalScreenMinutesToday
            )
            if (res.isSuccess) {
                _snackbarMessage.value = completedText
                ShieldRuleCache.resetSessionBlockedCounter()
            } else {
                _snackbarMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to save session"
            }
            _timerState.update {
                it.copy(
                    remainingSeconds = it.plannedMinutes * 60,
                    elapsedSeconds = 0,
                    hasStarted = false
                )
            }
        }
    }

    // --- Shield App Rules ---

    fun updateAppRule(
        rule: AppRule,
        enabled: Boolean = rule.ruleEnabled,
        blockShorts: Boolean = rule.blockShorts,
        dailyLimitMinutes: Int = rule.dailyLimitMinutes.toInt(),
        blockMode: BlockMode = BlockMode.safeValueOf(rule.blockMode)
    ) {
        val weakening = (rule.ruleEnabled && !enabled) ||
            (rule.blockShorts && !blockShorts) ||
            (rule.blockMode == BlockMode.STRICT.name && blockMode != BlockMode.STRICT)
        if (weakening && ShieldRuleCache.isTimedLockUnexpired() && !ShieldRuleCache.isInEmergencyPause()) {
            _snackbarMessage.value = "Cannot disable ${rule.appLabel} while Strict Mode is locked. Use 2-min Emergency Pause if urgent."
            return
        }
        viewModelScope.launch {
            repository.upsertAppRule(
                packageName = rule.packageName,
                appLabel = rule.appLabel,
                dailyLimitMinutes = dailyLimitMinutes,
                blockMode = blockMode,
                blockShorts = blockShorts,
                ruleEnabled = enabled
            ).onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "Could not update app limit"
            }
        }
    }

    fun addAppRule(packageName: String, appLabel: String, limitMinutes: Int, blockMode: BlockMode) {
        viewModelScope.launch {
            repository.upsertAppRule(
                packageName = packageName,
                appLabel = appLabel,
                dailyLimitMinutes = limitMinutes,
                blockMode = blockMode,
                blockShorts = true,
                ruleEnabled = true
            ).onSuccess {
                _snackbarMessage.value = "$appLabel added to blocker"
            }.onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "Could not add app rule"
            }
        }
    }

    // --- Multiplayer Study Rooms ---

    fun selectRoom(room: StudyRoom?) {
        _selectedRoom.value = room
    }

    fun createRoom(title: String, subject: String, visibility: RoomVisibility) {
        viewModelScope.launch {
            _roomsBusy.value = true
            val prof = profile.value
            val todayMin = dailyStats.value.firstOrNull { it.dateKey == repository.todayKey() }?.focusMinutes ?: 0L
            repository.createStudyRoom(
                title = title,
                subject = subject,
                visibility = visibility,
                displayName = prof?.displayName ?: "Focus Seeker",
                todayFocusMinutes = todayMin,
                streakCount = prof?.currentStreak ?: 0L
            ).onSuccess { room ->
                _selectedRoom.value = room
            }.onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "Failed to create room"
            }
            _roomsBusy.value = false
        }
    }

    fun joinRoomByCode(code: String) {
        viewModelScope.launch {
            _roomsBusy.value = true
            val prof = profile.value
            val todayMin = dailyStats.value.firstOrNull { it.dateKey == repository.todayKey() }?.focusMinutes ?: 0L
            repository.joinRoomByCode(
                codeInput = code,
                displayName = prof?.displayName ?: "Focus Seeker",
                todayFocusMinutes = todayMin,
                streakCount = prof?.currentStreak ?: 0L
            ).onSuccess { room ->
                _selectedRoom.value = room
            }.onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "Invalid room code"
            }
            _roomsBusy.value = false
        }
    }

    fun joinPublicRoom(room: StudyRoom) {
        viewModelScope.launch {
            _roomsBusy.value = true
            val prof = profile.value
            val todayMin = dailyStats.value.firstOrNull { it.dateKey == repository.todayKey() }?.focusMinutes ?: 0L
            repository.joinPublicRoom(
                room = room,
                displayName = prof?.displayName ?: "Focus Seeker",
                todayFocusMinutes = todayMin,
                streakCount = prof?.currentStreak ?: 0L
            ).onSuccess {
                _selectedRoom.value = it
            }.onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "Could not join room"
            }
            _roomsBusy.value = false
        }
    }

    fun leaveSelectedRoom() {
        val room = _selectedRoom.value ?: return
        viewModelScope.launch {
            repository.leaveStudyRoom(room).onSuccess {
                _selectedRoom.value = null
            }.onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "Failed to leave room"
            }
        }
    }

    fun sendPulse(message: String) {
        val room = _selectedRoom.value ?: return
        val name = profile.value?.displayName ?: "Student"
        viewModelScope.launch {
            repository.sendRoomPulse(room, name, message).onFailure {
                _snackbarMessage.value = it.localizedMessage ?: "Failed to send pulse"
            }
        }
    }

    // --- AI Focus Coach ---

    private fun buildStatsContext(): String {
        val prof = profile.value
        val todayStat = dailyStats.value.firstOrNull { it.dateKey == repository.todayKey() }
        val screenMin = _usageSnapshot.value.totalScreenMinutesToday
        val topApps = _usageSnapshot.value.topApps.take(3).joinToString(", ") { "${it.appLabel} (${it.minutesToday}m)" }
        return "Goal: ${_activeGoal.value}; Daily target: ${prof?.dailyGoalMinutes ?: 120}m; Today focused: ${todayStat?.focusMinutes ?: 0}m; " +
            "Streak: ${prof?.currentStreak ?: 0} days; Screen time today: ${screenMin}m; " +
            "Top apps: ${topApps.ifBlank { "No usage data yet" }}."
    }

    fun askCoach(prompt: String) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return
        val lang = _language.value
        viewModelScope.launch {
            _coachState.value = CoachUiState.Loading
            repository.saveCoachMessage("user", trimmed, lang)
            try {
                val reply = coachAiRepo.streamCoachReply(
                    userMessage = trimmed,
                    history = coachMessages.value,
                    statsContext = buildStatsContext(),
                    language = lang,
                    onChunk = { partial ->
                        _coachState.value = CoachUiState.Streaming(partial)
                    }
                )
                if (reply.isNotBlank()) {
                    repository.saveCoachMessage("model", reply, lang)
                    _coachState.value = CoachUiState.Success(reply)
                } else {
                    _coachState.value = CoachUiState.Error("Coach returned an empty response.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Coach reply timed out", e)
                _coachState.value = CoachUiState.Error("Response timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Coach generation failed", e)
                _coachState.value = CoachUiState.Error(e.localizedMessage ?: "AI Coach failed to respond.")
            }
        }
    }

    fun requestBlueprint(blueprintType: String) {
        val lang = _language.value
        viewModelScope.launch {
            _coachState.value = CoachUiState.Loading
            try {
                val bp = coachAiRepo.generateBlueprint(
                    blueprintType = blueprintType,
                    statsContext = buildStatsContext(),
                    language = lang
                )
                _coachState.value = CoachUiState.BlueprintReady(bp)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Blueprint timed out", e)
                _coachState.value = CoachUiState.Error("Blueprint timed out. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Blueprint failed", e)
                _coachState.value = CoachUiState.Error(e.localizedMessage ?: "Could not generate blueprint.")
            }
        }
    }

    fun clearCoachHistory() {
        viewModelScope.launch {
            repository.clearCoachMessages()
            _coachState.value = CoachUiState.Idle
        }
    }

    fun dismissCoachCard() {
        _coachState.value = CoachUiState.Idle
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        audioPlayer.stop()
        FocusNotificationHelper.dismiss(appContext)
    }

    companion object {
        fun formatSeconds(totalSeconds: Int): String {
            val mins = totalSeconds / 60
            val secs = totalSeconds % 60
            return "%02d:%02d".format(mins, secs)
        }
    }
}
