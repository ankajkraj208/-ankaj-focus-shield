package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOut
import com.example.data.AnkajRepository
import com.example.data.CoachAiRepository
import com.example.data.LanguagePreferences
import com.example.data.UsageStatsRepository
import com.example.data.configureAppCheck
import com.example.data.isFirebaseInitialized
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalAppStrings
import com.example.i18n.stringsFor
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CoachScreen
import com.example.ui.screens.FocusScreen
import com.example.ui.screens.InsightsScreen
import com.example.ui.screens.LanguagePillRow
import com.example.ui.screens.OfflineShieldApp
import com.example.ui.screens.SettingsSheet
import com.example.ui.screens.ShieldScreen
import com.example.ui.screens.StudyRoomsScreen
import com.example.ui.theme.AnkajTheme
import com.example.ui.viewmodel.AnkajViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AnkajTab(
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    FOCUS(Icons.Filled.Timer, Icons.Outlined.Timer),
    INSIGHTS(Icons.Filled.BarChart, Icons.Outlined.BarChart),
    SHIELD(Icons.Filled.Shield, Icons.Outlined.Shield),
    ROOMS(Icons.Filled.Groups, Icons.Outlined.Groups),
    COACH(Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Wire App Check with launch Intent BEFORE any Compose UI, ViewModel, or Firebase call
        configureAppCheck(this, intent)
        com.example.shield.ShieldRuleCache.init(applicationContext)

        // STEP 2: Pure OLED dark edge-to-edge bars
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            AnkajTheme {
                AnkajRootApp()
            }
        }
    }
}

@Composable
private fun AnkajRootApp() {
    val context = LocalContext.current
    val firebaseReady = remember(context) { isFirebaseInitialized(context) }

    if (!firebaseReady) {
        OfflineShieldApp()
        return
    }

    val scope = rememberCoroutineScope()
    val languagePrefs = remember(context) { LanguagePreferences(context.applicationContext) }
    val persistedLang by languagePrefs.languageFlow.collectAsState(initial = AppLanguage.EN)

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        CompositionLocalProvider(
            LocalAppLanguage provides persistedLang,
            LocalAppStrings provides stringsFor(persistedLang)
        ) {
            AuthScreen(
                selectedLanguage = persistedLang,
                onSelectLanguage = { lang ->
                    scope.launch { languagePrefs.setLanguage(lang) }
                },
                onAuthSuccess = { currentUser = Firebase.auth.currentUser }
            )
        }
    } else {
        key(user.uid) {
            val dbId = remember(context) { context.getString(R.string.firestore_database_id) }
            val vm: AnkajViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val db = FirebaseFirestore.getInstance(dbId)
                        AnkajViewModel(
                            appContext = context.applicationContext,
                            uid = user.uid,
                            repository = AnkajRepository(db),
                            usageRepo = UsageStatsRepository(context.applicationContext),
                            coachAiRepo = CoachAiRepository(),
                            languagePrefs = languagePrefs,
                            displayName = user.displayName,
                            photoUrl = user.photoUrl?.toString()
                        )
                    }
                }
            )
            AnkajMainShell(
                viewModel = vm,
                userEmail = user.email
            )
        }
    }
}

@Composable
private fun AnkajMainShell(
    viewModel: AnkajViewModel,
    userEmail: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val lang by viewModel.language.collectAsStateWithLifecycle()
    val strings = stringsFor(lang)

    val timer by viewModel.timerState.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val dailyStats by viewModel.dailyStats.collectAsStateWithLifecycle()
    val appRules by viewModel.appRules.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val usage by viewModel.usageSnapshot.collectAsStateWithLifecycle()
    val usageAccessEnabled by viewModel.usageAccessEnabled.collectAsStateWithLifecycle()
    val strictModeActive by viewModel.strictModeActive.collectAsStateWithLifecycle()
    val strictEndMs by viewModel.strictEndMs.collectAsStateWithLifecycle()
    val emergencyUntilMs by viewModel.emergencyUntilMs.collectAsStateWithLifecycle()
    val emergencyUsed by viewModel.emergencyUsed.collectAsStateWithLifecycle()
    val activeGoal by viewModel.activeGoal.collectAsStateWithLifecycle()
    val blockedCount by viewModel.blockedCount.collectAsStateWithLifecycle()
    val publicRooms by viewModel.publicRooms.collectAsStateWithLifecycle()
    val myRooms by viewModel.myRooms.collectAsStateWithLifecycle()
    val selectedRoom by viewModel.selectedRoom.collectAsStateWithLifecycle()
    val roomMembers by viewModel.activeRoomMembers.collectAsStateWithLifecycle()
    val roomPulses by viewModel.activeRoomPulses.collectAsStateWithLifecycle()
    val roomsBusy by viewModel.roomsBusy.collectAsStateWithLifecycle()
    val coachMessages by viewModel.coachMessages.collectAsStateWithLifecycle()
    val coachState by viewModel.coachState.collectAsStateWithLifecycle()
    val snackMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(AnkajTab.FOCUS) }
    var showSettings by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {}
    )

    // Refresh Usage Access & Accessibility state whenever user returns from Settings
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDeviceState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(snackMsg) {
        if (snackMsg != null) {
            snackbarHostState.showSnackbar(snackMsg.orEmpty())
            viewModel.consumeSnackbar()
        }
    }

    val todayKey = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val todayStat = dailyStats.firstOrNull { it.dateKey == todayKey }

    val tabLabel: (AnkajTab) -> String = { tab ->
        when (tab) {
            AnkajTab.FOCUS -> strings.navFocus
            AnkajTab.INSIGHTS -> strings.navInsights
            AnkajTab.SHIELD -> strings.navShield
            AnkajTab.ROOMS -> strings.navRooms
            AnkajTab.COACH -> strings.navCoach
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
            val useRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            tonalElevation = 0.dp
                        ) {
                            AnkajTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tabLabel(tab)
                                        )
                                    },
                                    label = { Text(tabLabel(tab), maxLines = 1) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            Spacer(Modifier.size(12.dp))
                            AnkajTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tabLabel(tab)
                                        )
                                    },
                                    label = { Text(tabLabel(tab)) }
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Minimal OLED Top Bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 720.dp)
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                LanguagePillRow(
                                    selected = lang,
                                    onSelect = viewModel::setLanguage
                                )
                                Spacer(Modifier.width(4.dp))
                                IconButton(
                                    onClick = { showSettings = true },
                                    modifier = Modifier.testTag("settings_button")
                                ) {
                                    Icon(
                                        Icons.Filled.Settings,
                                        contentDescription = strings.settingsTitle,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .widthIn(max = 720.dp)
                        ) {
                            when (currentTab) {
                                AnkajTab.FOCUS -> FocusScreen(
                                    timer = timer,
                                    profile = profile,
                                    todayStat = todayStat,
                                    blockedCount = blockedCount,
                                    onSelectMode = { mode -> viewModel.selectMode(mode) },
                                    onAdjustMinutes = viewModel::adjustPlannedMinutes,
                                    onSelectSubject = viewModel::setSubject,
                                    onToggleShield = viewModel::toggleShieldArmed,
                                    onSelectSound = viewModel::setAmbientSound,
                                    onStart = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context, Manifest.permission.POST_NOTIFICATIONS
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (!granted) {
                                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                        }
                                        viewModel.startTimer()
                                    },
                                    onPause = viewModel::pauseTimer,
                                    onReset = viewModel::resetTimer,
                                    onFinishSave = viewModel::completeSessionAndSave
                                )
                                AnkajTab.INSIGHTS -> InsightsScreen(
                                    usage = usage,
                                    dailyStats = dailyStats,
                                    onGrantUsageAccess = {
                                        UsageStatsRepository(context).openUsageAccessSettings()
                                    },
                                    onRefresh = viewModel::refreshDeviceState
                                )
                                AnkajTab.SHIELD -> ShieldScreen(
                                    appRules = appRules,
                                    installedApps = installedApps,
                                    usage = usage,
                                    usageAccessEnabled = usageAccessEnabled,
                                    strictModeActive = strictModeActive,
                                    strictEndMs = strictEndMs,
                                    emergencyUntilMs = emergencyUntilMs,
                                    emergencyUsed = emergencyUsed,
                                    activeGoal = activeGoal,
                                    onSetActiveGoal = viewModel::setActiveGoal,
                                    onActivateStrictLock = { mins ->
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context, Manifest.permission.POST_NOTIFICATIONS
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (!granted) {
                                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            }
                                        }
                                        viewModel.activateStrictLock(mins)
                                    },
                                    onDisableStrictLock = viewModel::disableStrictLock,
                                    onStartEmergencyPause = viewModel::startEmergencyPause,
                                    onEndEmergencyPause = viewModel::endEmergencyPauseEarly,
                                    onToggleManualApp = viewModel::toggleManualAppBlock,
                                    onBlockAllDistractions = viewModel::blockAllCommonDistractions,
                                    onOpenUsageAccessSettings = {
                                        UsageStatsRepository(context).openUsageAccessSettings()
                                    },
                                    onUpdateRule = viewModel::updateAppRule,
                                    onAddRule = viewModel::addAppRule
                                )
                                AnkajTab.ROOMS -> StudyRoomsScreen(
                                    publicRooms = publicRooms,
                                    myRooms = myRooms,
                                    selectedRoom = selectedRoom,
                                    members = roomMembers,
                                    pulses = roomPulses,
                                    busy = roomsBusy,
                                    onSelectRoom = viewModel::selectRoom,
                                    onCreateRoom = viewModel::createRoom,
                                    onJoinByCode = viewModel::joinRoomByCode,
                                    onJoinPublicRoom = viewModel::joinPublicRoom,
                                    onLeaveRoom = viewModel::leaveSelectedRoom,
                                    onSendPulse = viewModel::sendPulse
                                )
                                AnkajTab.COACH -> CoachScreen(
                                    messages = coachMessages,
                                    coachState = coachState,
                                    onAskCoach = viewModel::askCoach,
                                    onRequestBlueprint = viewModel::requestBlueprint,
                                    onStartBlueprintSession = { subject, minutes ->
                                        viewModel.launchBlueprintSession(subject, minutes)
                                        currentTab = AnkajTab.FOCUS
                                    },
                                    onClearChat = viewModel::clearCoachHistory,
                                    onDismissBlueprint = viewModel::dismissCoachCard
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showSettings) {
            SettingsSheet(
                profile = profile,
                userEmail = userEmail,
                selectedLanguage = lang,
                onSelectLanguage = viewModel::setLanguage,
                onUpdateGoalMinutes = { viewModel.updatePreferences(dailyGoalMinutes = it) },
                onUpdateStrictDefault = { viewModel.updatePreferences(strictModeDefault = it) },
                onSignOut = {
                    showSettings = false
                    signOut(credentialManager, scope)
                },
                onDismiss = { showSettings = false }
            )
        }
    }
}
