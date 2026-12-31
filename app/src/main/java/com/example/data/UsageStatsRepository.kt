package com.example.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import java.util.Calendar

data class AppUsageEntry(
    val packageName: String,
    val appLabel: String,
    val minutesToday: Int
)

data class DeviceUsageSnapshot(
    val hasPermission: Boolean,
    val totalScreenMinutesToday: Int,
    val topApps: List<AppUsageEntry>,
    val hourlyMinutes: List<Int>
)

class UsageStatsRepository(private val context: Context) {

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun openUsageAccessSettings() {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun loadTodayUsage(): DeviceUsageSnapshot {
        if (!hasUsageAccess()) {
            return DeviceUsageSnapshot(
                hasPermission = false,
                totalScreenMinutesToday = 0,
                topApps = emptyList(),
                hourlyMinutes = List(24) { 0 }
            )
        }

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return DeviceUsageSnapshot(true, 0, emptyList(), List(24) { 0 })

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startMs = cal.timeInMillis
        val endMs = System.currentTimeMillis()

        val aggregated = usm.queryAndAggregateUsageStats(startMs, endMs)
        val pm = context.packageManager
        val entries = mutableListOf<AppUsageEntry>()
        var totalMs = 0L

        for ((pkg, stats) in aggregated) {
            val fgMs = stats.totalTimeInForeground
            if (fgMs < 60_000L || pkg == context.packageName) continue
            totalMs += fgMs
            val label = try {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(appInfo).toString()
            } catch (_: PackageManager.NameNotFoundException) {
                pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
            }
            entries.add(
                AppUsageEntry(
                    packageName = pkg,
                    appLabel = label,
                    minutesToday = (fgMs / 60_000L).toInt()
                )
            )
        }

        val topApps = entries.sortedByDescending { it.minutesToday }.take(8)
        val hourly = IntArray(24)
        val events = usm.queryEvents(startMs, endMs)
        val event = android.app.usage.UsageEvents.Event()
        val lastResume = mutableMapOf<String, Long>()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg == context.packageName) continue
            @Suppress("DEPRECATION")
            when (event.eventType) {
                android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED -> {
                    lastResume[pkg] = event.timeStamp
                }
                android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED -> {
                    val start = lastResume.remove(pkg) ?: continue
                    val durationMs = (event.timeStamp - start).coerceAtLeast(0L)
                    val hourCal = Calendar.getInstance().apply { timeInMillis = start }
                    val hr = hourCal.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
                    hourly[hr] += (durationMs / 60_000L).toInt()
                }
            }
        }

        return DeviceUsageSnapshot(
            hasPermission = true,
            totalScreenMinutesToday = (totalMs / 60_000L).toInt(),
            topApps = topApps,
            hourlyMinutes = hourly.map { it.coerceAtMost(60) }
        )
    }

    fun getTodayMinutesForPackage(packageName: String): Int {
        if (!hasUsageAccess()) return 0
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return 0
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val stats = usm.queryAndAggregateUsageStats(cal.timeInMillis, System.currentTimeMillis())
        return ((stats[packageName]?.totalTimeInForeground ?: 0L) / 60_000L).toInt()
    }

    fun getForegroundPackageSince(sinceMs: Long): String? {
        if (!hasUsageAccess()) return null
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val endMs = System.currentTimeMillis()
        val events = try {
            usm.queryEvents(sinceMs.coerceAtMost(endMs), endMs)
        } catch (_: Exception) {
            return null
        }
        val event = android.app.usage.UsageEvents.Event()
        var latestPkg: String? = null
        var latestTs = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            @Suppress("DEPRECATION")
            val isResumed = event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND
            if (isResumed && event.timeStamp >= latestTs) {
                val pkg = event.packageName
                if (!pkg.isNullOrBlank()) {
                    latestPkg = pkg
                    latestTs = event.timeStamp
                }
            }
        }
        return latestPkg
    }
}
