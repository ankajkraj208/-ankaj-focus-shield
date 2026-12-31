package com.example.shield

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.BlockMode
import com.example.data.UsageStatsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Play-Protect-safe & UPI-safe Strict Mode Guard using ONLY UsageStatsManager.
 * No BIND_ACCESSIBILITY_SERVICE, SMS, or Notification Listener permissions are required,
 * so sideloaded APKs install cleanly and Google Pay / banking apps always work smoothly.
 */
class UsageGuardService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null
    private lateinit var usageRepo: UsageStatsRepository

    private var lastAlertPkg = ""
    private var lastAlertMs = 0L
    private var lastSeenForegroundPkg = ""
    private var lastCheckMs = 0L

    override fun onCreate() {
        super.onCreate()
        ShieldRuleCache.init(applicationContext)
        usageRepo = UsageStatsRepository(applicationContext)
        lastCheckMs = System.currentTimeMillis() - 3_000L
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopGuard()
            return START_NOT_STICKY
        }

        val notification = buildOngoingNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    ONGOING_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(ONGOING_NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }

        startMonitoring()
        return START_STICKY
    }

    private fun startMonitoring() {
        if (monitorJob?.isActive == true) return
        monitorJob = serviceScope.launch {
            while (isActive) {
                ShieldRuleCache.init(applicationContext)
                val strictRunning = ShieldRuleCache.isStrictLockSessionRunning()
                val hasActiveLimits = ShieldRuleCache.hasAnyEnabledRule()

                // Stop automatically if neither Strict Mode nor any active rule needs guarding
                if (!strictRunning && !hasActiveLimits) {
                    stopGuard()
                    break
                }

                if (usageRepo.hasUsageAccess()) {
                    val now = System.currentTimeMillis()
                    val resumedPkg = usageRepo.getForegroundPackageSince(lastCheckMs - 500L)
                    lastCheckMs = now
                    if (resumedPkg != null) {
                        lastSeenForegroundPkg = resumedPkg
                    }
                    val currentPkg = lastSeenForegroundPkg
                    if (currentPkg.isNotBlank() &&
                        currentPkg != packageName &&
                        !PaymentSafety.isProtectedPaymentOrSystemApp(currentPkg) &&
                        !ShieldRuleCache.isInEmergencyPause()
                    ) {
                        evaluateForegroundApp(currentPkg, now)
                    }
                }

                delay(1_100L)
            }
        }
    }

    private fun evaluateForegroundApp(pkg: String, now: Long) {
        // Cooldown so the user is not spammed continuously for the same app
        if (pkg == lastAlertPkg && now - lastAlertMs < 4_000L) return

        val strictEffective = ShieldRuleCache.isStrictCurrentlyEffective()
        val rule = ShieldRuleCache.ruleFor(pkg)
        val isBlockedApp = ShieldRuleCache.isPackageBlockedInStrictMode(pkg)

        if (strictEffective && isBlockedApp) {
            triggerGoalReminder(
                pkg = pkg,
                appLabel = ShieldRuleCache.labelFor(pkg),
                isStrict = true,
                reason = "strict_mode"
            )
            return
        }

        if (ShieldRuleCache.isTemporarilyAllowed(pkg)) return

        if (rule?.ruleEnabled == true) {
            val usedMinutes = usageRepo.getTodayMinutesForPackage(pkg)
            if (usedMinutes >= rule.dailyLimitMinutes) {
                triggerGoalReminder(
                    pkg = pkg,
                    appLabel = rule.appLabel,
                    isStrict = rule.blockMode == BlockMode.STRICT.name,
                    reason = "daily_limit"
                )
            }
        }
    }

    private fun triggerGoalReminder(
        pkg: String,
        appLabel: String,
        isStrict: Boolean,
        reason: String
    ) {
        lastAlertPkg = pkg
        lastAlertMs = System.currentTimeMillis()
        val blockedCount = ShieldRuleCache.recordBlockedEvent()

        val shieldIntent = Intent(this, MindfulShieldActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
            putExtra(MindfulShieldActivity.EXTRA_PKG, pkg)
            putExtra(MindfulShieldActivity.EXTRA_LABEL, appLabel)
            putExtra(MindfulShieldActivity.EXTRA_STRICT, isStrict)
            putExtra(MindfulShieldActivity.EXTRA_REASON, reason)
            putExtra(MindfulShieldActivity.EXTRA_BLOCKED_COUNT, blockedCount)
        }

        // Always post a high-priority Goal reminder banner (works cleanly on Android 10–16+ without Accessibility/Overlay)
        postGoalAlertNotification(appLabel, isStrict, shieldIntent)

        // Also try opening the Goal screen directly where the OS permits it
        try {
            startActivity(shieldIntent)
        } catch (_: Exception) {
            // High-priority heads-up notification above already delivered the Goal reminder
        }
    }

    private fun postGoalAlertNotification(
        appLabel: String,
        isStrict: Boolean,
        shieldIntent: Intent
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val pi = PendingIntent.getActivity(
            this,
            ALERT_NOTIFICATION_ID,
            shieldIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val goal = ShieldRuleCache.activeGoalText
        val title = if (isStrict) "$appLabel is locked — Back to focus" else "$appLabel limit reached"
        val text = "Your goal: $goal"

        val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .addAction(0, "Back to Ankaj", pi)
            .build()

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(ALERT_NOTIFICATION_ID, notification)
    }

    private fun buildOngoingNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            ONGOING_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val statusText = when {
            ShieldRuleCache.isInEmergencyPause() -> "Emergency pause active · auto re-locks soon"
            ShieldRuleCache.isStrictLockSessionRunning() -> "Strict Mode active · guarding blocked apps"
            else -> "Monitoring your daily app limits safely"
        }
        return NotificationCompat.Builder(this, ONGOING_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Ankaj Focus Guard")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pi)
            .build()
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ongoing = NotificationChannel(
                ONGOING_CHANNEL_ID,
                "Focus Guard Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when Ankaj Strict Mode or daily app limits are active."
                setShowBadge(false)
            }
            val alert = NotificationChannel(
                ALERT_CHANNEL_ID,
                "Distraction Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Reminds you of your active goal when you open a blocked app."
                enableVibration(true)
            }
            nm.createNotificationChannel(ongoing)
            nm.createNotificationChannel(alert)
        }
    }

    private fun stopGuard() {
        monitorJob?.cancel()
        monitorJob = null
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
            // Ignored
        }
        stopSelf()
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val ONGOING_CHANNEL_ID = "ankaj_usage_guard_status"
        private const val ALERT_CHANNEL_ID = "ankaj_usage_guard_alerts"
        private const val ONGOING_NOTIFICATION_ID = 2001
        private const val ALERT_NOTIFICATION_ID = 2002
        private const val ACTION_START = "com.example.shield.ACTION_START_GUARD"
        private const val ACTION_STOP = "com.example.shield.ACTION_STOP_GUARD"

        fun sync(context: Context) {
            ShieldRuleCache.init(context.applicationContext)
            val usageRepo = UsageStatsRepository(context.applicationContext)
            val shouldRun = usageRepo.hasUsageAccess() &&
                (ShieldRuleCache.isStrictLockSessionRunning() || ShieldRuleCache.hasAnyEnabledRule())
            if (shouldRun) {
                start(context)
            } else {
                stop(context)
            }
        }

        fun start(context: Context) {
            val intent = Intent(context, UsageGuardService::class.java).apply {
                action = ACTION_START
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Gracefully skip if OS temporarily disallows FGS start
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, UsageGuardService::class.java))
            } catch (_: Exception) {
                // Ignored
            }
        }
    }
}
