package com.example.shield

import android.content.Context
import android.content.SharedPreferences
import com.example.data.AppRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Persistent + in-memory shield state shared between UI/ViewModel and
 * UsageGuardService so strict guarding works even after the app is
 * backgrounded, swiped from Recents, or restarted by Android.
 *
 * Timed Strict Mode cannot be turned off before strictEndTimestampMs.
 * Only a single 2-minute emergency pause is allowed per timed lock session;
 * once those 2 minutes pass, Strict Mode automatically re-locks.
 */
object ShieldRuleCache {
    private const val PREFS_NAME = "ankaj_shield_prefs"
    private const val KEY_STRICT_ACTIVE = "strict_active"
    private const val KEY_STRICT_END_MS = "strict_end_ms"
    private const val KEY_EMERGENCY_UNTIL_MS = "emergency_until_ms"
    private const val KEY_EMERGENCY_USED = "emergency_used_for_lock"
    private const val KEY_SHIELD_ARMED = "shield_armed"
    private const val KEY_ACTIVE_GOAL = "active_goal"
    private const val KEY_ACTIVE_SUBJECT = "active_subject"
    private const val KEY_DAILY_GOAL_MIN = "daily_goal_min"
    private const val KEY_TODAY_FOCUS_MIN = "today_focus_min"
    private const val KEY_STREAK = "streak_days"
    private const val KEY_BLOCKED_PKGS = "blocked_packages"
    private const val KEY_SHORTS_PKGS = "shorts_packages"
    private const val KEY_BLOCKED_COUNT = "blocked_today_count"
    private const val KEY_STRICT_PKGS_LABELS = "pkg_labels_csv"

    const val EMERGENCY_PAUSE_MS = 120_000L // Exactly 2 minutes

    private val rulesByPackage = ConcurrentHashMap<String, AppRule>()
    private val labelByPackage = ConcurrentHashMap<String, String>()
    private val tempAllowanceUntil = ConcurrentHashMap<String, Long>()

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    var focusShieldArmed: Boolean = true
        set(value) {
            field = value
            prefs?.edit()?.putBoolean(KEY_SHIELD_ARMED, value)?.apply()
        }

    @Volatile
    var strictSessionActive: Boolean = false
        private set

    @Volatile
    var strictEndTimestampMs: Long = 0L
        private set

    @Volatile
    var emergencyPauseUntilMs: Long = 0L
        private set

    @Volatile
    var emergencyUsedForCurrentLock: Boolean = false
        private set

    @Volatile
    var activeGoalText: String = "Stay focused on your goal"
        private set

    @Volatile
    var activeSubject: String = "Deep Work"
        private set

    @Volatile
    var dailyGoalMinutes: Int = 120
        private set

    @Volatile
    var todayFocusMinutes: Int = 0
        private set

    @Volatile
    var streakDays: Int = 0
        private set

    private val _blockedTodayCount = MutableStateFlow(0)
    val blockedTodayCount: StateFlow<Int> = _blockedTodayCount.asStateFlow()

    private val _strictModeFlow = MutableStateFlow(false)
    val strictModeFlow: StateFlow<Boolean> = _strictModeFlow.asStateFlow()

    private val _strictEndMsFlow = MutableStateFlow(0L)
    val strictEndMsFlow: StateFlow<Long> = _strictEndMsFlow.asStateFlow()

    private val _emergencyUntilMsFlow = MutableStateFlow(0L)
    val emergencyUntilMsFlow: StateFlow<Long> = _emergencyUntilMsFlow.asStateFlow()

    private val _emergencyUsedFlow = MutableStateFlow(false)
    val emergencyUsedFlow: StateFlow<Boolean> = _emergencyUsedFlow.asStateFlow()

    private val _manualBlockedPackages = MutableStateFlow<Set<String>>(emptySet())
    val manualBlockedPackages: StateFlow<Set<String>> = _manualBlockedPackages.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            focusShieldArmed = sp.getBoolean(KEY_SHIELD_ARMED, true)
            strictSessionActive = sp.getBoolean(KEY_STRICT_ACTIVE, false)
            strictEndTimestampMs = sp.getLong(KEY_STRICT_END_MS, 0L)
            emergencyPauseUntilMs = sp.getLong(KEY_EMERGENCY_UNTIL_MS, 0L)
            emergencyUsedForCurrentLock = sp.getBoolean(KEY_EMERGENCY_USED, false)
            activeGoalText = sp.getString(KEY_ACTIVE_GOAL, "Stay focused on your goal") ?: "Stay focused on your goal"
            activeSubject = sp.getString(KEY_ACTIVE_SUBJECT, "Deep Work") ?: "Deep Work"
            dailyGoalMinutes = sp.getInt(KEY_DAILY_GOAL_MIN, 120)
            todayFocusMinutes = sp.getInt(KEY_TODAY_FOCUS_MIN, 0)
            streakDays = sp.getInt(KEY_STREAK, 0)
            _blockedTodayCount.value = sp.getInt(KEY_BLOCKED_COUNT, 0)

            // Reconcile expiry right on startup
            isStrictLockSessionRunning()
            isInEmergencyPause()
            _strictModeFlow.value = strictSessionActive
            _strictEndMsFlow.value = strictEndTimestampMs
            _emergencyUntilMsFlow.value = emergencyPauseUntilMs
            _emergencyUsedFlow.value = emergencyUsedForCurrentLock

            val savedBlocked = sp.getStringSet(KEY_BLOCKED_PKGS, emptySet())?.toSet() ?: emptySet()
            _manualBlockedPackages.value = savedBlocked
            restoreLabels(sp.getString(KEY_STRICT_PKGS_LABELS, "").orEmpty())
        }
    }

    private fun restoreLabels(raw: String) {
        if (raw.isBlank()) return
        raw.split(";;").forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0 && idx < pair.length - 1) {
                labelByPackage[pair.substring(0, idx)] = pair.substring(idx + 1)
            }
        }
    }

    private fun persistLabels() {
        val raw = labelByPackage.entries.joinToString(";;") { "${it.key}=${it.value.replace(";;", " ")}" }
        prefs?.edit()?.putString(KEY_STRICT_PKGS_LABELS, raw)?.apply()
    }

    /**
     * Returns true if a Strict Mode lock session is still active (even if currently
     * paused during a 2-minute emergency break). Auto-clears once strictEndTimestampMs passes.
     */
    fun isStrictLockSessionRunning(): Boolean {
        if (!strictSessionActive) return false
        if (strictEndTimestampMs > 0L && System.currentTimeMillis() >= strictEndTimestampMs) {
            clearStrictState()
            return false
        }
        return true
    }

    /**
     * Returns true if the timed Strict Mode lock is NOT yet expired and cannot be cancelled early.
     */
    fun isTimedLockUnexpired(): Boolean {
        return isStrictLockSessionRunning() &&
            strictEndTimestampMs > 0L &&
            System.currentTimeMillis() < strictEndTimestampMs
    }

    /**
     * Returns true if the user is currently inside their 2-minute emergency pause window.
     * Auto-clears once the 2 minutes expire so blocking immediately resumes.
     */
    fun isInEmergencyPause(): Boolean {
        if (emergencyPauseUntilMs <= 0L) return false
        if (System.currentTimeMillis() >= emergencyPauseUntilMs) {
            emergencyPauseUntilMs = 0L
            _emergencyUntilMsFlow.value = 0L
            prefs?.edit()?.putLong(KEY_EMERGENCY_UNTIL_MS, 0L)?.commit()
            return false
        }
        return true
    }

    /**
     * Returns true if Strict Mode should actively auto-exit blocked apps RIGHT NOW.
     * Returns false while inside the 2-minute emergency pause or after timer ends.
     */
    fun isStrictCurrentlyEffective(): Boolean {
        if (!isStrictLockSessionRunning()) return false
        if (isInEmergencyPause()) return false
        return true
    }

    private fun clearStrictState() {
        strictSessionActive = false
        strictEndTimestampMs = 0L
        emergencyPauseUntilMs = 0L
        emergencyUsedForCurrentLock = false
        _strictModeFlow.value = false
        _strictEndMsFlow.value = 0L
        _emergencyUntilMsFlow.value = 0L
        _emergencyUsedFlow.value = false
        prefs?.edit()
            ?.putBoolean(KEY_STRICT_ACTIVE, false)
            ?.putLong(KEY_STRICT_END_MS, 0L)
            ?.putLong(KEY_EMERGENCY_UNTIL_MS, 0L)
            ?.putBoolean(KEY_EMERGENCY_USED, false)
            ?.commit()
    }

    /**
     * Activates Strict Mode or disables it only if allowed (not locked by an unexpired timer).
     * Returns true if the requested state change succeeded.
     */
    fun setStrictMode(active: Boolean, endTimestampMs: Long = 0L): Boolean {
        if (active) {
            // If already locked with a longer timed session, keep the longer lock & preserve emergencyUsed
            val now = System.currentTimeMillis()
            if (isTimedLockUnexpired() && (endTimestampMs == 0L || endTimestampMs < strictEndTimestampMs)) {
                return true
            }
            val isNewLock = !isStrictLockSessionRunning() || (endTimestampMs > strictEndTimestampMs && endTimestampMs > now)
            strictSessionActive = true
            strictEndTimestampMs = endTimestampMs
            if (isNewLock) {
                emergencyPauseUntilMs = 0L
                emergencyUsedForCurrentLock = false
            }
            _strictModeFlow.value = true
            _strictEndMsFlow.value = strictEndTimestampMs
            _emergencyUntilMsFlow.value = emergencyPauseUntilMs
            _emergencyUsedFlow.value = emergencyUsedForCurrentLock
            prefs?.edit()
                ?.putBoolean(KEY_STRICT_ACTIVE, true)
                ?.putLong(KEY_STRICT_END_MS, strictEndTimestampMs)
                ?.putLong(KEY_EMERGENCY_UNTIL_MS, emergencyPauseUntilMs)
                ?.putBoolean(KEY_EMERGENCY_USED, emergencyUsedForCurrentLock)
                ?.commit()
            return true
        } else {
            // Block early disable for timed Strict Mode sessions
            if (isTimedLockUnexpired()) {
                return false
            }
            clearStrictState()
            return true
        }
    }

    /**
     * Starts a 2-minute emergency pause during an active Strict Mode session.
     * Allowed once per timed Strict Mode session; automatically re-locks after 2 minutes.
     */
    fun startEmergencyPause(): Boolean {
        if (!isStrictLockSessionRunning()) return false
        if (isInEmergencyPause()) return false
        if (emergencyUsedForCurrentLock && strictEndTimestampMs > 0L) return false

        val now = System.currentTimeMillis()
        val pauseEnd = if (strictEndTimestampMs > 0L) {
            minOf(now + EMERGENCY_PAUSE_MS, strictEndTimestampMs)
        } else {
            now + EMERGENCY_PAUSE_MS
        }
        emergencyPauseUntilMs = pauseEnd
        if (strictEndTimestampMs > 0L) {
            emergencyUsedForCurrentLock = true
        }
        _emergencyUntilMsFlow.value = pauseEnd
        _emergencyUsedFlow.value = emergencyUsedForCurrentLock
        prefs?.edit()
            ?.putLong(KEY_EMERGENCY_UNTIL_MS, pauseEnd)
            ?.putBoolean(KEY_EMERGENCY_USED, emergencyUsedForCurrentLock)
            ?.commit()
        return true
    }

    /**
     * Ends the 2-minute emergency pause early and immediately re-locks Strict Mode.
     */
    fun endEmergencyPauseEarly() {
        emergencyPauseUntilMs = 0L
        _emergencyUntilMsFlow.value = 0L
        prefs?.edit()?.putLong(KEY_EMERGENCY_UNTIL_MS, 0L)?.commit()
    }

    fun updateGoalContext(
        goalText: String? = null,
        subject: String? = null,
        dailyGoalMin: Int? = null,
        todayFocusMin: Int? = null,
        streak: Int? = null
    ) {
        val editor = prefs?.edit()
        if (goalText != null) {
            val clean = goalText.trim().ifBlank { "Stay focused on your goal" }.take(120)
            activeGoalText = clean
            editor?.putString(KEY_ACTIVE_GOAL, clean)
        }
        if (subject != null) {
            val clean = subject.trim().ifBlank { "Deep Work" }.take(40)
            activeSubject = clean
            editor?.putString(KEY_ACTIVE_SUBJECT, clean)
        }
        if (dailyGoalMin != null) {
            dailyGoalMinutes = dailyGoalMin.coerceIn(10, 720)
            editor?.putInt(KEY_DAILY_GOAL_MIN, dailyGoalMinutes)
        }
        if (todayFocusMin != null) {
            todayFocusMinutes = todayFocusMin.coerceAtLeast(0)
            editor?.putInt(KEY_TODAY_FOCUS_MIN, todayFocusMinutes)
        }
        if (streak != null) {
            streakDays = streak.coerceAtLeast(0)
            editor?.putInt(KEY_STREAK, streakDays)
        }
        editor?.apply()
    }

    fun updateRules(rules: List<AppRule>) {
        rulesByPackage.clear()
        val enabledBlocked = mutableSetOf<String>()
        val shortsEnabled = mutableSetOf<String>()
        rules.forEach { rule ->
            rulesByPackage[rule.packageName] = rule
            labelByPackage[rule.packageName] = rule.appLabel
            if (rule.ruleEnabled) enabledBlocked.add(rule.packageName)
            if (rule.ruleEnabled && rule.blockShorts) shortsEnabled.add(rule.packageName)
        }
        _manualBlockedPackages.value = enabledBlocked
        prefs?.edit()
            ?.putStringSet(KEY_BLOCKED_PKGS, enabledBlocked)
            ?.putStringSet(KEY_SHORTS_PKGS, shortsEnabled)
            ?.apply()
        persistLabels()
    }

    fun isPackageBlockedInStrictMode(packageName: String): Boolean {
        val rule = rulesByPackage[packageName]
        if (rule != null) return rule.ruleEnabled
        return packageName in _manualBlockedPackages.value
    }

    fun toggleLocalBlockedPackage(packageName: String, appLabel: String): Boolean {
        val current = _manualBlockedPackages.value.toMutableSet()
        val nowBlocked = if (packageName in current) {
            current.remove(packageName)
            false
        } else {
            current.add(packageName)
            true
        }
        labelByPackage[packageName] = appLabel
        _manualBlockedPackages.value = current.toSet()
        val shorts = (prefs?.getStringSet(KEY_SHORTS_PKGS, emptySet())?.toMutableSet() ?: mutableSetOf()).apply {
            if (nowBlocked) add(packageName) else remove(packageName)
        }
        prefs?.edit()
            ?.putStringSet(KEY_BLOCKED_PKGS, current)
            ?.putStringSet(KEY_SHORTS_PKGS, shorts)
            ?.apply()
        persistLabels()
        return nowBlocked
    }

    fun setLocalBlockedPackages(apps: List<Pair<String, String>>) {
        val current = _manualBlockedPackages.value.toMutableSet()
        val shorts = prefs?.getStringSet(KEY_SHORTS_PKGS, emptySet())?.toMutableSet() ?: mutableSetOf()
        apps.forEach { (pkg, label) ->
            current.add(pkg)
            shorts.add(pkg)
            labelByPackage[pkg] = label
        }
        _manualBlockedPackages.value = current.toSet()
        prefs?.edit()
            ?.putStringSet(KEY_BLOCKED_PKGS, current)
            ?.putStringSet(KEY_SHORTS_PKGS, shorts)
            ?.apply()
        persistLabels()
    }

    fun toggleLocalShortsPackage(packageName: String, appLabel: String, enabled: Boolean) {
        labelByPackage[packageName] = appLabel
        val shorts = prefs?.getStringSet(KEY_SHORTS_PKGS, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (enabled) shorts.add(packageName) else shorts.remove(packageName)
        prefs?.edit()?.putStringSet(KEY_SHORTS_PKGS, shorts)?.apply()
        persistLabels()
    }

    fun currentLocalAppRules(): List<AppRule> {
        val shorts = prefs?.getStringSet(KEY_SHORTS_PKGS, emptySet()) ?: emptySet()
        return _manualBlockedPackages.value.sorted().map { pkg ->
            AppRule(
                id = pkg,
                packageName = pkg,
                appLabel = labelFor(pkg),
                dailyLimitMinutes = 20L,
                blockMode = "STRICT",
                blockShorts = pkg in shorts,
                ruleEnabled = true
            )
        }
    }

    fun isShortsBlockedFor(packageName: String): Boolean {
        val rule = rulesByPackage[packageName]
        if (rule != null) return rule.ruleEnabled && rule.blockShorts
        val saved = prefs?.getStringSet(KEY_SHORTS_PKGS, null)
        return if (saved != null) packageName in saved else focusShieldArmed
    }

    fun labelFor(packageName: String): String =
        rulesByPackage[packageName]?.appLabel
            ?: labelByPackage[packageName]
            ?: packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }

    fun hasAnyEnabledRule(): Boolean {
        if (rulesByPackage.values.any { it.ruleEnabled }) return true
        return _manualBlockedPackages.value.isNotEmpty()
    }

    fun ruleFor(packageName: String): AppRule? = rulesByPackage[packageName]

    fun grantTempAllowance(packageName: String, durationMs: Long = 120_000L) {
        tempAllowanceUntil[packageName] = System.currentTimeMillis() + durationMs
    }

    fun isTemporarilyAllowed(packageName: String): Boolean {
        val until = tempAllowanceUntil[packageName] ?: return false
        return System.currentTimeMillis() < until
    }

    fun recordBlockedEvent(): Int {
        val next = _blockedTodayCount.value + 1
        _blockedTodayCount.value = next
        prefs?.edit()?.putInt(KEY_BLOCKED_COUNT, next)?.apply()
        return next
    }

    fun resetSessionBlockedCounter() {
        _blockedTodayCount.value = 0
        prefs?.edit()?.putInt(KEY_BLOCKED_COUNT, 0)?.apply()
    }
}
