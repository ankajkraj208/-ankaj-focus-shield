package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.data.AppRule
import com.example.data.BlockMode
import com.example.data.DeviceUsageSnapshot
import com.example.data.InstalledAppInfo
import com.example.i18n.LocalAppStrings
import com.example.shield.MindfulShieldActivity
import com.example.shield.ShieldRuleCache
import kotlinx.coroutines.delay

private val QUICK_ADD_APPS = listOf(
    "com.google.android.youtube" to "YouTube",
    "com.instagram.android" to "Instagram",
    "com.facebook.katana" to "Facebook",
    "com.android.chrome" to "Chrome",
    "com.snapchat.android" to "Snapchat",
    "com.zhiliaoapp.musically" to "TikTok",
    "com.twitter.android" to "X / Twitter",
    "com.reddit.frontpage" to "Reddit"
)

@Composable
fun ShieldScreen(
    appRules: List<AppRule>,
    installedApps: List<InstalledAppInfo>,
    usage: DeviceUsageSnapshot,
    accessibilityEnabled: Boolean,
    strictModeActive: Boolean,
    strictEndMs: Long,
    emergencyUntilMs: Long,
    emergencyUsed: Boolean,
    activeGoal: String,
    onSetActiveGoal: (String) -> Unit,
    onActivateStrictLock: (Int) -> Unit,
    onDisableStrictLock: () -> Unit,
    onStartEmergencyPause: () -> Unit,
    onEndEmergencyPause: () -> Unit,
    onToggleManualApp: (InstalledAppInfo) -> Unit,
    onBlockAllDistractions: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onUpdateRule: (AppRule, Boolean, Boolean, Int, BlockMode) -> Unit,
    onAddRule: (String, String, Int, BlockMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var showDisclosure by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showEmergencyDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedDuration by remember { mutableStateOf(60) } // 30, 60, 120, 0 (manual)
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(strictModeActive, strictEndMs, emergencyUntilMs) {
        while (strictModeActive || emergencyUntilMs > 0L) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
            // Auto-reconcile lock & 2-min pause expiration immediately in UI
            ShieldRuleCache.isStrictLockSessionRunning()
            ShieldRuleCache.isInEmergencyPause()
        }
    }

    val usageMap = remember(usage.topApps) { usage.topApps.associateBy { it.packageName } }
    val enabledRulePkgs = remember(appRules) {
        appRules.filter { it.ruleEnabled }.map { it.packageName }.toSet()
    }
    val filteredInstalled = remember(installedApps, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) installedApps
        else installedApps.filter {
            it.appLabel.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    val isTimedLock = strictModeActive && strictEndMs > nowMs
    val inEmergencyPause = strictModeActive && emergencyUntilMs > nowMs
    val strictLeftSec = if (isTimedLock) ((strictEndMs - nowMs) / 1000L).toInt() else 0
    val emergencyLeftSec = if (inEmergencyPause) ((emergencyUntilMs - nowMs) / 1000L).toInt() else 0
    val formatClock: (Int) -> String = { totalSec ->
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.shieldTitle, style = MaterialTheme.typography.headlineLarge)
            Surface(
                shape = RoundedCornerShape(100.dp),
                color = if (accessibilityEnabled) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(
                    1.dp,
                    if (accessibilityEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    else MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                )
            ) {
                Text(
                    text = if (accessibilityEnabled) strings.accessibilityOn else strings.accessibilityOff,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (accessibilityEnabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Accessibility Service Setup Warning
        if (!accessibilityEnabled) {
            OledCard(
                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text("Turn ON Auto-Exit Blocker Service", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Without Accessibility Service, Android cannot auto-exit YouTube, Instagram, Facebook or Chrome. Tap below → Downloaded Apps → Ankaj → Turn ON.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { showDisclosure = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("enable_shield_service_button")
                ) {
                    Text(strings.enableShieldBtn)
                }
            }
        } else {
            OledCard(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Auto-Exit Blocker is Active", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            "${enabledRulePkgs.size} apps locked during Strict Mode. Google Pay, UPI & bank apps are always excluded.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Paying on GPay / PhonePe? Pause service briefly if bank warns.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier.testTag("upi_pause_service_button")
                    ) {
                        Text("Pause", color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
        }

        // MASTER STRICT MODE LOCK + GOAL POP-UP CONFIG
        OledCard(
            containerColor = when {
                inEmergencyPause -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
                strictModeActive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f)
                else -> MaterialTheme.colorScheme.surfaceContainer
            },
            borderColor = when {
                inEmergencyPause -> MaterialTheme.colorScheme.secondary
                strictModeActive -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.outline
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                        imageVector = when {
                            inEmergencyPause -> Icons.Filled.WarningAmber
                            strictModeActive -> Icons.Filled.Lock
                            else -> Icons.Filled.LockOpen
                        },
                        contentDescription = null,
                        tint = when {
                            inEmergencyPause -> MaterialTheme.colorScheme.secondary
                            strictModeActive -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.primary
                        }
                    )
                    Column {
                        Text(
                            text = when {
                                inEmergencyPause -> "Emergency Pause Active"
                                strictModeActive -> "Strict Mode is LOCKED"
                                else -> "Strict Mode App Blocker"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = when {
                                inEmergencyPause -> MaterialTheme.colorScheme.secondary
                                strictModeActive -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onBackground
                            }
                        )
                        Text(
                            text = when {
                                inEmergencyPause -> "Re-locks in ${formatClock(emergencyLeftSec)} · Timer left: ${formatClock(strictLeftSec)}"
                                isTimedLock -> "Cannot turn off early · ${formatClock(strictLeftSec)} left"
                                strictModeActive -> "Manual lock · Unlock or take 2-min pause"
                                else -> "Locks selected apps · 2-min emergency pause only"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Goal Pop-up Message Input
            OutlinedTextField(
                value = activeGoal,
                onValueChange = onSetActiveGoal,
                label = { Text("Goal shown in pop-up") },
                leadingIcon = { Icon(Icons.Filled.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                placeholder = { Text("e.g., Crack JEE · Finish Physics Ch 4") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("shield_goal_input")
            )

            if (!strictModeActive) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(30 to "30m", 60 to "1h", 120 to "2h", 0 to "Manual").forEach { (mins, label) ->
                        val active = selectedDuration == mins
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = if (active) MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (active) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable { selectedDuration = mins }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (selectedDuration > 0) {
                        "Timed lock (${selectedDuration}m) cannot be cancelled early. Only one 2-min emergency pause is allowed."
                    } else {
                        "Manual lock stays ON until you unlock it."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (strictModeActive && enabledRulePkgs.isEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Tip: Select apps below or tap 'Block All' so Strict Mode knows which apps to exit.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    !strictModeActive -> {
                        Button(
                            onClick = { onActivateStrictLock(selectedDuration) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("strict_master_toggle_button")
                        ) {
                            Text("Turn ON Strict Mode")
                        }
                    }
                    inEmergencyPause -> {
                        Button(
                            onClick = onEndEmergencyPause,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("end_emergency_pause_button")
                        ) {
                            Text("Re-Lock Now (${formatClock(emergencyLeftSec)})")
                        }
                    }
                    isTimedLock -> {
                        Button(
                            onClick = { showEmergencyDialog = true },
                            enabled = !emergencyUsed,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.secondary,
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("emergency_pause_button")
                        ) {
                            Icon(
                                imageVector = if (emergencyUsed) Icons.Filled.Lock else Icons.Filled.Timer,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (emergencyUsed) "Locked (${formatClock(strictLeftSec)}) · Pause used"
                                else "Emergency Pause (2m)"
                            )
                        }
                    }
                    else -> {
                        Button(
                            onClick = onDisableStrictLock,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onBackground
                            ),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("strict_master_toggle_button")
                        ) {
                            Text("Unlock Strict Mode")
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        val preview = android.content.Intent(context, MindfulShieldActivity::class.java).apply {
                            putExtra(MindfulShieldActivity.EXTRA_PKG, "com.instagram.android")
                            putExtra(MindfulShieldActivity.EXTRA_LABEL, "Instagram")
                            putExtra(MindfulShieldActivity.EXTRA_STRICT, true)
                            putExtra(MindfulShieldActivity.EXTRA_REASON, "strict_mode")
                        }
                        context.startActivity(preview)
                    },
                    modifier = Modifier.height(48.dp).testTag("preview_goal_popup_button")
                ) {
                    Icon(Icons.Filled.Visibility, contentDescription = "Preview Goal Pop-up", modifier = Modifier.size(18.dp))
                }
            }
        }

        // ALL DOWNLOADED APPS PICKER (Manual Select)
        OledCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Installed Apps to Block", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${enabledRulePkgs.size} selected · Select any app on your phone",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = onBlockAllDistractions,
                    modifier = Modifier.testTag("block_all_distractions_button")
                ) {
                    Text("Block All", color = MaterialTheme.colorScheme.primary)
                }
            }

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search YouTube, Chrome, Instagram...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().testTag("installed_apps_search")
            )

            Spacer(Modifier.height(12.dp))

            if (filteredInstalled.isEmpty()) {
                Text(
                    "No matching apps found. You can still add core distraction apps using Block All above.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    filteredInstalled.take(40).forEach { app ->
                        val isBlocked = app.packageName in enabledRulePkgs
                        val iconBitmap = remember(app.packageName) {
                            try {
                                app.icon?.toBitmap(width = 72, height = 72)?.asImageBitmap()
                            } catch (_: Exception) {
                                null
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleManualApp(app) }
                                .testTag("app_pick_${app.packageName}"),
                            shape = MaterialTheme.shapes.medium,
                            color = if (isBlocked) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (isBlocked) MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.outline
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (iconBitmap != null) {
                                        Image(
                                            bitmap = iconBitmap,
                                            contentDescription = app.appLabel,
                                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Filled.Android, contentDescription = null, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                    Column {
                                        Text(app.appLabel, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                                        Text(
                                            text = if (app.isCommonDistraction) "Distraction app" else app.packageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (app.isCommonDistraction) MaterialTheme.colorScheme.secondary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Checkbox(
                                    checked = isBlocked,
                                    onCheckedChange = { onToggleManualApp(app) },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = MaterialTheme.colorScheme.error,
                                        checkmarkColor = MaterialTheme.colorScheme.onError
                                    )
                                )
                            }
                        }
                    }
                    if (filteredInstalled.size > 40) {
                        Text(
                            text = "Showing 40 of ${filteredInstalled.size} apps. Use search above to find any app.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }

        // Dedicated Short-Form Feed Switches
        OledCard {
            Text(strings.reelsShortsTitle, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            val shortTargets = listOf(
                Triple("com.google.android.youtube", strings.youtubeShorts, "YouTube"),
                Triple("com.instagram.android", strings.instagramReels, "Instagram"),
                Triple("com.snapchat.android", strings.snapchatSpotlight, "Snapchat"),
                Triple("com.facebook.katana", strings.facebookReels, "Facebook")
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shortTargets.forEach { (pkg, label, fallbackAppName) ->
                    val existing = appRules.firstOrNull { it.packageName == pkg }
                    val checked = existing?.let { it.ruleEnabled && it.blockShorts } ?: false
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                            Text(fallbackAppName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = checked,
                            onCheckedChange = { next ->
                                if (existing != null) {
                                    onUpdateRule(
                                        existing,
                                        if (next) true else existing.ruleEnabled,
                                        next,
                                        existing.dailyLimitMinutes.toInt(),
                                        BlockMode.safeValueOf(existing.blockMode)
                                    )
                                } else if (next) {
                                    onAddRule(pkg, fallbackAppName, 20, BlockMode.STRICT)
                                }
                            }
                        )
                    }
                }
            }
        }

        // Active App Limits Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.appLimitsTitle, style = MaterialTheme.typography.titleLarge)
            OutlinedButton(onClick = { showAddDialog = true }, modifier = Modifier.testTag("add_app_rule_button")) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.addRuleBtn)
            }
        }

        appRules.forEach { rule ->
            val usedMin = usageMap[rule.packageName]?.minutesToday ?: 0
            val capMin = rule.dailyLimitMinutes.toInt().coerceAtLeast(5)
            val mode = BlockMode.safeValueOf(rule.blockMode)
            val over = usedMin >= capMin
            OledCard(
                borderColor = if (over && rule.ruleEnabled) MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.outline
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(rule.appLabel, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "$usedMin / $capMin ${strings.minutesUnit} · ${strings.dailyCapLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = rule.ruleEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateRule(rule, enabled, rule.blockShorts, capMin, mode)
                        }
                    )
                }

                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (usedMin.toFloat() / capMin.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(100.dp)),
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple(BlockMode.SOFT_PAUSE, strings.softPause, Icons.Filled.SelfImprovement),
                        Triple(BlockMode.STRICT, strings.strictLock, Icons.Filled.Lock)
                    ).forEach { (candidate, lbl, icon) ->
                        val active = mode == candidate
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clickable {
                                    onUpdateRule(rule, rule.ruleEnabled, rule.blockShorts, capMin, candidate)
                                },
                            shape = MaterialTheme.shapes.small,
                            color = if (active && candidate == BlockMode.STRICT) MaterialTheme.colorScheme.errorContainer
                            else if (active) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (active && candidate == BlockMode.STRICT) MaterialTheme.colorScheme.error
                                else if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    icon,
                                    contentDescription = null,
                                    tint = if (active && candidate == BlockMode.STRICT) MaterialTheme.colorScheme.error
                                    else if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    lbl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active && candidate == BlockMode.STRICT) MaterialTheme.colorScheme.error
                                    else if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }

    if (showDisclosure) {
        AlertDialog(
            onDismissRequest = { showDisclosure = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text(strings.disclosureTitle) },
            text = {
                Text(
                    strings.disclosureBody + "\n\nAfter tapping Agree, open: Downloaded Apps → Ankaj → Turn ON.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisclosure = false
                        onOpenAccessibilitySettings()
                    },
                    modifier = Modifier.testTag("disclosure_accept_button")
                ) {
                    Text(strings.disclosureAccept)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisclosure = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showAddDialog) {
        val available = QUICK_ADD_APPS.filter { (pkg, _) -> appRules.none { it.packageName == pkg } }
            .ifEmpty { QUICK_ADD_APPS }
        var selectedApp by remember { mutableStateOf(available.first()) }
        var limitSlider by remember { mutableFloatStateOf(20f) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text(strings.addRuleBtn) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    available.take(6).forEach { entry ->
                        val active = entry.first == selectedApp.first
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { selectedApp = entry },
                            shape = MaterialTheme.shapes.small,
                            color = if (active) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(entry.second)
                                if (active) Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Text("${strings.dailyCapLabel}: ${limitSlider.toInt()} ${strings.minutesUnit}")
                    Slider(value = limitSlider, onValueChange = { limitSlider = it }, valueRange = 5f..120f)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onAddRule(selectedApp.first, selectedApp.second, limitSlider.toInt(), BlockMode.STRICT)
                    showAddDialog = false
                }) { Text(strings.addRuleBtn) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showEmergencyDialog) {
        var waitSeconds by remember { mutableStateOf(5) }
        LaunchedEffect(Unit) {
            while (waitSeconds > 0) {
                delay(1000L)
                waitSeconds--
            }
        }
        AlertDialog(
            onDismissRequest = { showEmergencyDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            icon = {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
            },
            title = { Text("Emergency 2-Min Pause") },
            text = {
                Text(
                    "Strict Mode cannot be turned off before the timer ends (${formatClock(strictLeftSec)} left).\n\n" +
                        "If this is a genuine emergency, you can pause blocking for exactly 2 minutes. " +
                        "After 2:00, Strict Mode will automatically re-lock. This can only be used once per lock session.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEmergencyDialog = false
                        onStartEmergencyPause()
                    },
                    enabled = waitSeconds == 0,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    modifier = Modifier.testTag("confirm_emergency_pause_button")
                ) {
                    Text(if (waitSeconds > 0) "Wait ${waitSeconds}s..." else "Pause for 2 Min")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmergencyDialog = false }) {
                    Text("Stay Locked")
                }
            }
        )
    }
}
