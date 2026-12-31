package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.audio.AmbientAudioPlayer
import com.example.audio.AmbientSound
import com.example.data.AppRule
import com.example.data.BlockMode
import com.example.data.FocusMode
import com.example.data.InstalledAppInfo
import com.example.data.InstalledAppsRepository
import com.example.data.LanguagePreferences
import com.example.data.UsageStatsRepository
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.i18n.stringsFor
import com.example.notifications.FocusNotificationHelper
import com.example.shield.ShieldRuleCache
import com.example.shield.UsageGuardService
import com.example.ui.viewmodel.TimerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class OfflineTab { FOCUS, SHIELD, INSIGHTS }

/**
 * Crash-proof local mode shown ONLY when the APK was built without
 * app/google-services.json (for example from a GitHub Actions export that omitted it).
 * Provides full real Focus Timer, Strict Mode App Blocker (with auto-exit, Goal pop-up,
 * and 2-minute emergency pause), Reels/Shorts Blocker, Insights, and all 13 languages
 * using Android device APIs & local SharedPreferences — zero fake auth or mock data.
 */
@Composable
fun OfflineShieldApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val languagePrefs = remember(context) { LanguagePreferences(context.applicationContext) }
    val usageRepo = remember(context) { UsageStatsRepository(context.applicationContext) }
    val appsRepo = remember(context) { InstalledAppsRepository(context.applicationContext) }
    val audioPlayer = remember { AmbientAudioPlayer() }

    val lang by languagePrefs.languageFlow.collectAsState(initial = AppLanguage.EN)
    val strings = stringsFor(lang)

    var tab by remember { mutableStateOf(OfflineTab.SHIELD) }
    var installedApps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var appRules by remember { mutableStateOf(ShieldRuleCache.currentLocalAppRules()) }
    var usage by remember { mutableStateOf(usageRepo.loadTodayUsage()) }
    var usageAccessEnabled by remember {
        mutableStateOf(usageRepo.hasUsageAccess())
    }
    var activeGoal by remember { mutableStateOf(ShieldRuleCache.activeGoalText) }
    var timer by remember { mutableStateOf(TimerState()) }
    var localTodayMinutes by remember { mutableIntStateOf(ShieldRuleCache.todayFocusMinutes) }
    val strictModeActive by ShieldRuleCache.strictModeFlow.collectAsState()
    val strictEndMs by ShieldRuleCache.strictEndMsFlow.collectAsState()
    val emergencyUntilMs by ShieldRuleCache.emergencyUntilMsFlow.collectAsState()
    val emergencyUsed by ShieldRuleCache.emergencyUsedFlow.collectAsState()
    val blockedCount by ShieldRuleCache.blockedTodayCount.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {}
    )

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    fun refreshLocalDeviceState() {
        usage = usageRepo.loadTodayUsage()
        usageAccessEnabled = usageRepo.hasUsageAccess()
        appRules = ShieldRuleCache.currentLocalAppRules()
        ShieldRuleCache.isStrictLockSessionRunning()
        ShieldRuleCache.isInEmergencyPause()
        UsageGuardService.sync(context)
    }

    LaunchedEffect(Unit) {
        ShieldRuleCache.init(context.applicationContext)
        activeGoal = ShieldRuleCache.activeGoalText
        localTodayMinutes = ShieldRuleCache.todayFocusMinutes
        appRules = ShieldRuleCache.currentLocalAppRules()
        installedApps = withContext(Dispatchers.IO) { appsRepo.loadLaunchableApps() }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshLocalDeviceState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            audioPlayer.stop()
        }
    }

    // Local focus timer tick
    LaunchedEffect(timer.isRunning, timer.mode) {
        while (timer.isRunning) {
            delay(1000L)
            val newElapsed = timer.elapsedSeconds + 1
            if (timer.mode == FocusMode.STOPWATCH) {
                timer = timer.copy(elapsedSeconds = newElapsed)
                FocusNotificationHelper.showRunningNotification(
                    context, timer.subject, formatOfflineSeconds(newElapsed)
                )
            } else {
                val newRem = (timer.remainingSeconds - 1).coerceAtLeast(0)
                timer = timer.copy(remainingSeconds = newRem, elapsedSeconds = newElapsed)
                FocusNotificationHelper.showRunningNotification(
                    context, timer.subject, formatOfflineSeconds(newRem)
                )
                if (newRem == 0) {
                    val mins = (newElapsed / 60).coerceAtLeast(1)
                    localTodayMinutes += mins
                    ShieldRuleCache.updateGoalContext(todayFocusMin = localTodayMinutes)
                    audioPlayer.stop()
                    FocusNotificationHelper.dismiss(context)
                    timer = timer.copy(
                        isRunning = false,
                        hasStarted = false,
                        remainingSeconds = timer.plannedMinutes * 60,
                        elapsedSeconds = 0
                    )
                    snackbarHostState.showSnackbar("Focus session completed ($mins min)!")
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalAppLanguage provides lang,
        LocalAppStrings provides strings
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 0.dp
                    ) {
                        val items = listOf(
                            Triple(OfflineTab.FOCUS, strings.navFocus, Pair(Icons.Filled.Timer, Icons.Outlined.Timer)),
                            Triple(OfflineTab.SHIELD, strings.navShield, Pair(Icons.Filled.Shield, Icons.Outlined.Shield)),
                            Triple(OfflineTab.INSIGHTS, strings.navInsights, Pair(Icons.Filled.BarChart, Icons.Outlined.BarChart))
                        )
                        items.forEach { (item, label, icons) ->
                            val selected = tab == item
                            NavigationBarItem(
                                selected = selected,
                                onClick = { tab = item },
                                icon = { Icon(if (selected) icons.first else icons.second, contentDescription = label) },
                                label = { Text(label, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag("offline_nav_${item.name.lowercase()}")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .widthIn(max = 720.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Top Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                            Text(
                                text = "ANKAJ",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        LanguagePillRow(
                            selected = lang,
                            onSelect = { next -> scope.launch { languagePrefs.setLanguage(next) } }
                        )
                    }

                    // Compact info banner explaining Cloud features need google-services.json
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Filled.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Local mode — Strict Blocker & Timer active. Add app/google-services.json to enable Google Sign-In & Cloud.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (tab) {
                            OfflineTab.FOCUS -> FocusScreen(
                                timer = timer,
                                profile = null,
                                todayStat = null,
                                blockedCount = blockedCount,
                                onSelectMode = { mode ->
                                    if (!timer.isRunning) {
                                        val mins = when (mode) {
                                            FocusMode.FOCUS -> 45
                                            FocusMode.POMODORO -> 25
                                            FocusMode.STRICT -> 50
                                            FocusMode.STOPWATCH -> 0
                                        }
                                        timer = timer.copy(
                                            mode = mode,
                                            plannedMinutes = mins,
                                            remainingSeconds = mins * 60,
                                            elapsedSeconds = 0,
                                            hasStarted = false
                                        )
                                    }
                                },
                                onAdjustMinutes = { mins ->
                                    if (!timer.isRunning && timer.mode != FocusMode.STOPWATCH) {
                                        val c = mins.coerceIn(5, 180)
                                        timer = timer.copy(plannedMinutes = c, remainingSeconds = c * 60, elapsedSeconds = 0)
                                    }
                                },
                                onSelectSubject = { subj ->
                                    val clean = subj.take(40)
                                    timer = timer.copy(subject = clean)
                                    ShieldRuleCache.updateGoalContext(subject = clean)
                                },
                                onToggleShield = {
                                    val next = !timer.shieldArmed
                                    ShieldRuleCache.focusShieldArmed = next
                                    timer = timer.copy(shieldArmed = next)
                                },
                                onSelectSound = { sound ->
                                    timer = timer.copy(ambientSound = sound)
                                    if (timer.isRunning) audioPlayer.setSound(sound)
                                },
                                onStart = {
                                    ensureNotificationPermission()
                                    ShieldRuleCache.focusShieldArmed = timer.shieldArmed
                                    ShieldRuleCache.updateGoalContext(goalText = activeGoal, subject = timer.subject)
                                    if (timer.mode == FocusMode.STRICT) {
                                        val endMs = System.currentTimeMillis() + timer.remainingSeconds * 1000L
                                        ShieldRuleCache.setStrictMode(true, endMs)
                                        UsageGuardService.sync(context)
                                    }
                                    if (timer.ambientSound != AmbientSound.OFF) audioPlayer.setSound(timer.ambientSound)
                                    timer = timer.copy(isRunning = true, hasStarted = true)
                                },
                                onPause = {
                                    audioPlayer.stop()
                                    FocusNotificationHelper.dismiss(context)
                                    timer = timer.copy(isRunning = false)
                                },
                                onReset = {
                                    audioPlayer.stop()
                                    FocusNotificationHelper.dismiss(context)
                                    timer = timer.copy(
                                        isRunning = false,
                                        hasStarted = false,
                                        remainingSeconds = timer.plannedMinutes * 60,
                                        elapsedSeconds = 0
                                    )
                                },
                                onFinishSave = {
                                    val mins = (timer.elapsedSeconds / 60).coerceAtLeast(1)
                                    localTodayMinutes += mins
                                    ShieldRuleCache.updateGoalContext(todayFocusMin = localTodayMinutes)
                                    audioPlayer.stop()
                                    FocusNotificationHelper.dismiss(context)
                                    timer = timer.copy(
                                        isRunning = false,
                                        hasStarted = false,
                                        remainingSeconds = timer.plannedMinutes * 60,
                                        elapsedSeconds = 0
                                    )
                                    scope.launch { snackbarHostState.showSnackbar("Saved locally ($mins min)!") }
                                }
                            )

                            OfflineTab.SHIELD -> ShieldScreen(
                                appRules = appRules,
                                installedApps = installedApps,
                                usage = usage,
                                usageAccessEnabled = usageAccessEnabled,
                                strictModeActive = strictModeActive,
                                strictEndMs = strictEndMs,
                                emergencyUntilMs = emergencyUntilMs,
                                emergencyUsed = emergencyUsed,
                                activeGoal = activeGoal,
                                onSetActiveGoal = { text ->
                                    activeGoal = text.take(120)
                                    ShieldRuleCache.updateGoalContext(goalText = activeGoal)
                                },
                                onActivateStrictLock = { mins ->
                                    ensureNotificationPermission()
                                    val endMs = if (mins > 0) System.currentTimeMillis() + mins * 60_000L else 0L
                                    ShieldRuleCache.focusShieldArmed = true
                                    ShieldRuleCache.updateGoalContext(goalText = activeGoal, subject = timer.subject)
                                    ShieldRuleCache.setStrictMode(true, endMs)
                                    UsageGuardService.sync(context)
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            if (usageAccessEnabled) "Strict Mode LOCKED — Focus Guard active!"
                                            else "Strict Mode armed — enable Usage Access above."
                                        )
                                    }
                                },
                                onDisableStrictLock = {
                                    if (!ShieldRuleCache.setStrictMode(false, 0L)) {
                                        scope.launch { snackbarHostState.showSnackbar("Locked until timer ends — use 2-min Emergency Pause.") }
                                    } else {
                                        UsageGuardService.sync(context)
                                    }
                                },
                                onStartEmergencyPause = {
                                    if (ShieldRuleCache.startEmergencyPause()) {
                                        UsageGuardService.sync(context)
                                        scope.launch { snackbarHostState.showSnackbar("Emergency pause ON for 2 min — auto re-locks after 2:00.") }
                                    }
                                },
                                onEndEmergencyPause = {
                                    ShieldRuleCache.endEmergencyPauseEarly()
                                    UsageGuardService.sync(context)
                                    scope.launch { snackbarHostState.showSnackbar("Emergency pause ended — Strict Mode LOCKED.") }
                                },
                                onToggleManualApp = { app ->
                                    val currentlyBlocked = ShieldRuleCache.isPackageBlockedInStrictMode(app.packageName)
                                    if (currentlyBlocked && ShieldRuleCache.isTimedLockUnexpired() && !ShieldRuleCache.isInEmergencyPause()) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Locked until timer ends — cannot unblock ${app.appLabel}.")
                                        }
                                    } else {
                                        ShieldRuleCache.toggleLocalBlockedPackage(app.packageName, app.appLabel)
                                        appRules = ShieldRuleCache.currentLocalAppRules()
                                        UsageGuardService.sync(context)
                                    }
                                },
                                onBlockAllDistractions = {
                                    val targets = installedApps.filter { it.isCommonDistraction }
                                        .map { it.packageName to it.appLabel }
                                        .ifEmpty {
                                            listOf(
                                                "com.google.android.youtube" to "YouTube",
                                                "com.instagram.android" to "Instagram",
                                                "com.facebook.katana" to "Facebook",
                                                "com.android.chrome" to "Chrome",
                                                "com.snapchat.android" to "Snapchat"
                                            )
                                        }
                                    ShieldRuleCache.setLocalBlockedPackages(targets)
                                    appRules = ShieldRuleCache.currentLocalAppRules()
                                    UsageGuardService.sync(context)
                                    scope.launch {
                                        snackbarHostState.showSnackbar("${targets.size} distraction apps added to Strict Block list")
                                    }
                                },
                                onOpenUsageAccessSettings = {
                                    usageRepo.openUsageAccessSettings()
                                },
                                onUpdateRule = { rule, enabled, blockShorts, _, _ ->
                                    val weakening = (rule.ruleEnabled && !enabled) || (rule.blockShorts && !blockShorts)
                                    if (weakening && ShieldRuleCache.isTimedLockUnexpired() && !ShieldRuleCache.isInEmergencyPause()) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Cannot disable ${rule.appLabel} while Strict Mode is locked.")
                                        }
                                    } else {
                                        if (enabled != rule.ruleEnabled) {
                                            ShieldRuleCache.toggleLocalBlockedPackage(rule.packageName, rule.appLabel)
                                        }
                                        ShieldRuleCache.toggleLocalShortsPackage(rule.packageName, rule.appLabel, blockShorts)
                                        appRules = ShieldRuleCache.currentLocalAppRules()
                                        UsageGuardService.sync(context)
                                    }
                                },
                                onAddRule = { pkg, label, _, _ ->
                                    if (!ShieldRuleCache.isPackageBlockedInStrictMode(pkg)) {
                                        ShieldRuleCache.toggleLocalBlockedPackage(pkg, label)
                                    }
                                    ShieldRuleCache.toggleLocalShortsPackage(pkg, label, true)
                                    appRules = ShieldRuleCache.currentLocalAppRules()
                                    UsageGuardService.sync(context)
                                }
                            )

                            OfflineTab.INSIGHTS -> InsightsScreen(
                                usage = usage,
                                dailyStats = emptyList(),
                                onGrantUsageAccess = { usageRepo.openUsageAccessSettings() },
                                onRefresh = { refreshLocalDeviceState() }
                            )
                        }
                    }
                    Spacer(Modifier.size(2.dp))
                }
            }
        }
    }
}

private fun formatOfflineSeconds(totalSeconds: Int): String {
    val mins = totalSeconds / 60
    val secs = totalSeconds % 60
    return "%02d:%02d".format(mins, secs)
}
