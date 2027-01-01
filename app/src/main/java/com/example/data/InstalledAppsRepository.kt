package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import com.example.shield.AnkajShieldAccessibilityService

data class InstalledAppInfo(
    val packageName: String,
    val appLabel: String,
    val isCommonDistraction: Boolean,
    val icon: Drawable? = null
)

class InstalledAppsRepository(private val context: Context) {

    fun loadLaunchableApps(): List<InstalledAppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val myPkg = context.packageName
        val seen = mutableSetOf<String>()
        val result = mutableListOf<InstalledAppInfo>()

        for (ri in resolveInfos) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == myPkg ||
                pkg in SYSTEM_EXCLUDED ||
                AnkajShieldAccessibilityService.isProtectedPaymentPackage(pkg) ||
                !seen.add(pkg)
            ) continue
            val label = try {
                ri.loadLabel(pm).toString().ifBlank { pkg.substringAfterLast('.') }
            } catch (_: Exception) {
                pkg.substringAfterLast('.')
            }
            val icon = try {
                ri.loadIcon(pm)
            } catch (_: Exception) {
                null
            }
            val isDistraction = pkg in COMMON_DISTRACTION_PACKAGES ||
                label.lowercase() in COMMON_DISTRACTION_LABELS
            result.add(
                InstalledAppInfo(
                    packageName = pkg,
                    appLabel = label,
                    isCommonDistraction = isDistraction,
                    icon = icon
                )
            )
        }

        return result.sortedWith(
            compareByDescending<InstalledAppInfo> { it.isCommonDistraction }
                .thenBy { it.appLabel.lowercase() }
        )
    }

    companion object {
        val COMMON_DISTRACTION_PACKAGES = setOf(
            "com.google.android.youtube",
            "com.instagram.android",
            "com.facebook.katana",
            "com.facebook.lite",
            "com.facebook.orca",
            "com.android.chrome",
            "com.snapchat.android",
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.twitter.android",
            "com.reddit.frontpage",
            "com.whatsapp",
            "org.telegram.messenger",
            "com.netflix.mediaclient",
            "in.startv.hotstar",
            "com.jio.media.ondemand",
            "com.amazon.avod.thirdpartyclient",
            "tv.twitch.android.app",
            "com.discord",
            "com.pinterest",
            "com.linkedin.android",
            "com.brave.browser",
            "org.mozilla.firefox",
            "com.opera.browser",
            "com.microsoft.emmx",
            "in.mohalla.sharechat",
            "in.mohalla.video",
            "com.eterno.shortvideos",
            "com.pubg.imobile",
            "com.dts.freefireth",
            "com.dts.freefiremax",
            "com.supercell.clashofclans",
            "com.supercell.brawlstars",
            "com.activision.callofduty.shooter"
        )

        private val COMMON_DISTRACTION_LABELS = setOf(
            "youtube", "instagram", "facebook", "chrome", "snapchat",
            "twitter", "x", "reddit", "tiktok", "netflix", "hotstar",
            "telegram", "discord", "pinterest", "moj", "josh", "sharechat",
            "bgmi", "free fire", "shorts", "reels"
        )

        private val SYSTEM_EXCLUDED = setOf(
            "com.android.settings",
            "com.android.systemui",
            "com.google.android.dialer",
            "com.android.dialer",
            "com.android.phone",
            "com.android.contacts",
            "com.android.mms",
            "com.google.android.apps.messaging",
            "com.android.emergency",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller",
            "com.android.vending"
        )
    }
}
