package com.example.shield

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.data.BlockMode
import com.example.data.UsageStatsRepository

class AnkajShieldAccessibilityService : AccessibilityService() {

    private var lastTriggerMs = 0L
    private var lastTriggerPkg = ""
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var usageRepo: UsageStatsRepository

    override fun onCreate() {
        super.onCreate()
        ShieldRuleCache.init(applicationContext)
        usageRepo = UsageStatsRepository(applicationContext)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        ShieldRuleCache.init(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return

        // Always ignore Ankaj, launchers, critical system UI, and ALL payment / UPI / banking apps
        if (pkg == packageName || isProtectedPaymentOrSystemApp(pkg)) {
            return
        }

        // Ensure cache is initialized even after process restart
        ShieldRuleCache.init(applicationContext)

        val now = System.currentTimeMillis()
        // Prevent duplicate rapid-fire launches for the same app within 900ms
        if (pkg == lastTriggerPkg && now - lastTriggerMs < 900L) return

        // During an active 2-minute Emergency Pause, let all apps open normally.
        // Blocking automatically resumes the instant those 2 minutes expire.
        if (ShieldRuleCache.isInEmergencyPause()) return

        val strictActive = ShieldRuleCache.isStrictCurrentlyEffective()
        val rule = ShieldRuleCache.ruleFor(pkg)
        val isBlockedApp = ShieldRuleCache.isPackageBlockedInStrictMode(pkg)

        // 1. STRICT MODE: Immediately auto-exit ANY manually selected / distraction app and show Goal Pop-up
        if (strictActive && isBlockedApp) {
            forceExitAndShowGoalPopup(
                pkg = pkg,
                appLabel = ShieldRuleCache.labelFor(pkg),
                isStrict = true,
                reason = "strict_mode"
            )
            return
        }

        // Allow temporary 2-min mindfulness pass ONLY when Strict Mode is NOT active
        if (ShieldRuleCache.isTemporarilyAllowed(pkg)) return

        // 2. Targeted Reels / Shorts / Spotlight feed blocker
        // Strictly read window content ONLY for the 4 supported short-video apps (never banking/other apps)
        if (pkg in SHORT_FEED_PACKAGES &&
            ShieldRuleCache.focusShieldArmed &&
            ShieldRuleCache.isShortsBlockedFor(pkg)
        ) {
            val root = rootInActiveWindow
            if (root != null && detectShortFormFeed(pkg, root)) {
                val isStrictRule = rule?.blockMode == BlockMode.STRICT.name
                forceExitAndShowGoalPopup(
                    pkg = pkg,
                    appLabel = ShieldRuleCache.labelFor(pkg),
                    isStrict = isStrictRule,
                    reason = "short_feed"
                )
                return
            }
        }

        // 3. Daily Usage Cap check (when Usage Access is granted)
        if (rule?.ruleEnabled == true && usageRepo.hasUsageAccess()) {
            val usedMinutes = usageRepo.getTodayMinutesForPackage(pkg)
            if (usedMinutes >= rule.dailyLimitMinutes) {
                forceExitAndShowGoalPopup(
                    pkg = pkg,
                    appLabel = rule.appLabel,
                    isStrict = rule.blockMode == BlockMode.STRICT.name,
                    reason = "daily_limit"
                )
            }
        }
    }

    private fun detectShortFormFeed(pkg: String, root: AccessibilityNodeInfo): Boolean {
        return when (pkg) {
            "com.google.android.youtube" -> {
                findAnyViewId(
                    root,
                    listOf(
                        "com.google.android.youtube:id/reel_recycler",
                        "com.google.android.youtube:id/reel_player_page_container",
                        "com.google.android.youtube:id/reel_watch_fragment_root"
                    )
                )
            }
            "com.instagram.android" -> {
                findAnyViewId(
                    root,
                    listOf(
                        "com.instagram.android:id/clips_viewer_view_pager",
                        "com.instagram.android:id/clips_video_container"
                    )
                )
            }
            "com.facebook.katana" -> {
                findAnyViewId(root, listOf("com.facebook.katana:id/reels_viewer_container"))
            }
            "com.snapchat.android" -> {
                findAnyViewId(root, listOf("com.snapchat.android:id/spotlight_feed"))
            }
            else -> false
        }
    }

    private fun findAnyViewId(root: AccessibilityNodeInfo, ids: List<String>): Boolean {
        for (id in ids) {
            val nodes = try {
                root.findAccessibilityNodeInfosByViewId(id)
            } catch (_: Exception) {
                emptyList()
            }
            if (!nodes.isNullOrEmpty()) return true
        }
        return false
    }

    private fun forceExitAndShowGoalPopup(
        pkg: String,
        appLabel: String,
        isStrict: Boolean,
        reason: String
    ) {
        lastTriggerMs = System.currentTimeMillis()
        lastTriggerPkg = pkg
        val blockedCount = ShieldRuleCache.recordBlockedEvent()

        // Immediately exit the distraction app back to Home screen (never leaves user inside the app)
        if (reason == "short_feed") {
            performGlobalAction(GLOBAL_ACTION_BACK)
        } else {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }

        // Launch Goal Pop-Up immediately over top so the user sees their goal front and center
        mainHandler.postDelayed({
            val intent = Intent(this, MindfulShieldActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
                putExtra(MindfulShieldActivity.EXTRA_PKG, pkg)
                putExtra(MindfulShieldActivity.EXTRA_LABEL, appLabel)
                putExtra(MindfulShieldActivity.EXTRA_STRICT, isStrict)
                putExtra(MindfulShieldActivity.EXTRA_REASON, reason)
                putExtra(MindfulShieldActivity.EXTRA_BLOCKED_COUNT, blockedCount)
            }
            startActivity(intent)
        }, if (reason == "short_feed") 80L else 120L)
    }

    override fun onInterrupt() {
        // No-op
    }

    companion object {
        private val SHORT_FEED_PACKAGES = setOf(
            "com.google.android.youtube",
            "com.instagram.android",
            "com.facebook.katana",
            "com.snapchat.android"
        )

        val PROTECTED_PAYMENT_PACKAGES = setOf(
            "com.google.android.apps.nbu.paisa.user", // Google Pay (GPay)
            "com.google.android.apps.walletnfcrel",   // Google Wallet
            "com.phonepe.app",                        // PhonePe
            "com.phonepe.app.business",               // PhonePe Business
            "net.one97.paytm",                        // Paytm
            "com.paytm.business",                     // Paytm Business
            "in.org.npci.upiapp",                     // BHIM UPI
            "com.dreamplug.androidapp",               // CRED
            "com.mobikwik_new",                       // MobiKwik
            "com.freecharge.android",                 // Freecharge
            "com.naviapp",                            // Navi UPI
            "com.slice.pay",                          // slice
            "com.csam.icici.bank.imobile",            // iMobile ICICI
            "com.sbi.lotusintouch",                   // YONO SBI
            "com.sbi.upi",                            // BHIM SBI Pay
            "com.snapwork.hdfc",                      // HDFC Bank
            "com.msf.kbank.mobile",                   // Kotak 811
            "com.axis.mobile",                        // Axis Mobile
            "com.samsung.android.spay",               // Samsung Pay
            "com.bankofbaroda.mconnect"               // bob World
        )

        private val IGNORED_SYSTEM_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.inputmethod.latin",
            "com.google.android.inputmethod.latin",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller",
            "com.google.android.dialer",
            "com.android.dialer",
            "com.android.phone",
            "com.android.emergency"
        )

        fun isProtectedPaymentPackage(pkg: String): Boolean {
            if (pkg in PROTECTED_PAYMENT_PACKAGES) return true
            val lower = pkg.lowercase()
            return lower.contains(".upi") ||
                lower.contains("npci") ||
                lower.contains("paisa") ||
                lower.contains("paytm") ||
                lower.contains("phonepe") ||
                lower.contains(".bank.") ||
                lower.contains("banking") ||
                lower.endsWith(".bank")
        }

        private fun isProtectedPaymentOrSystemApp(pkg: String): Boolean {
            return pkg in IGNORED_SYSTEM_PACKAGES ||
                pkg.contains("launcher", ignoreCase = true) ||
                isProtectedPaymentPackage(pkg)
        }

        fun isServiceEnabled(context: Context): Boolean {
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val colonSplitter = TextUtils.SimpleStringSplitter(':')
            colonSplitter.setString(enabledServices)
            val expected = "${context.packageName}/${AnkajShieldAccessibilityService::class.java.name}"
            while (colonSplitter.hasNext()) {
                val component = colonSplitter.next()
                if (component.equals(expected, ignoreCase = true)) return true
            }
            return false
        }

        fun openAccessibilitySettings(context: Context) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
