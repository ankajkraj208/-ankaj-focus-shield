package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.DailyStat
import com.example.data.DeviceUsageSnapshot
import com.example.i18n.LocalAppStrings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun InsightsScreen(
    usage: DeviceUsageSnapshot,
    dailyStats: List<DailyStat>,
    onGrantUsageAccess: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    val todayFocus = (dailyStats.firstOrNull { it.dateKey == todayKey }?.focusMinutes ?: 0L).toInt()
    val totalScreen = usage.totalScreenMinutesToday
    val ratioDenom = (todayFocus + totalScreen).coerceAtLeast(1)
    val focusShare = todayFocus.toFloat() / ratioDenom.toFloat()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.insightsTitle, style = MaterialTheme.typography.headlineLarge)
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.testTag("insights_refresh_button")
            ) {
                Icon(
                    Icons.Filled.Refresh,
                    contentDescription = strings.refresh,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!usage.hasPermission) {
            OledCard(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                        Icons.Filled.Smartphone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(strings.grantUsageTitle, style = MaterialTheme.typography.titleLarge)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    strings.grantUsageBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onGrantUsageAccess,
                    modifier = Modifier.testTag("grant_usage_access_button")
                ) {
                    Text(strings.grantAccessBtn)
                }
            }
        }

        // Screen Time & Focus Ratio
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OledCard(modifier = Modifier.weight(1f)) {
                Text(strings.screenTimeToday, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                val hrs = totalScreen / 60
                val mins = totalScreen % 60
                Text(
                    text = if (hrs > 0) "${hrs}h ${mins}m" else "${mins}m",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            OledCard(modifier = Modifier.weight(1f)) {
                Text(strings.todayFocus, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${todayFocus}m",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Focus vs Screen bar
        OledCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(strings.focusRatioLabel, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${(focusShare * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { focusShare },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(100.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.secondaryContainer
            )
        }

        // Hourly Usage Bar Chart
        OledCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.BarChart, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                Text(strings.hourlyActivity, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(16.dp))
            val barColor = MaterialTheme.colorScheme.primary
            val mutedBarColor = MaterialTheme.colorScheme.surfaceContainerHigh
            val maxMin = (usage.hourlyMinutes.maxOrNull() ?: 1).coerceAtLeast(15)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            ) {
                val count = usage.hourlyMinutes.size.coerceAtLeast(1)
                val gap = 4.dp.toPx()
                val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
                usage.hourlyMinutes.forEachIndexed { idx, mins ->
                    val frac = (mins.toFloat() / maxMin.toFloat()).coerceIn(0f, 1f)
                    val barH = (frac * size.height).coerceAtLeast(6.dp.toPx())
                    val x = idx * (barW + gap)
                    drawRoundRect(
                        color = if (mins > 0) barColor else mutedBarColor,
                        topLeft = Offset(x, size.height - barH),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("00:00", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("12:00", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("23:00", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // 7-Day Focus Heatmap
        OledCard {
            Text(strings.weeklyHeatmap, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(14.dp))
            val statMap = dailyStats.associateBy { it.dateKey }
            val sdfKey = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val sdfLabel = SimpleDateFormat("EEE", Locale.US)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (daysAgo in 6 downTo 0) {
                    val date = Date(System.currentTimeMillis() - daysAgo * 86_400_000L)
                    val key = sdfKey.format(date)
                    val mins = (statMap[key]?.focusMinutes ?: 0L).toInt()
                    val alpha = when {
                        mins >= 90 -> 1.0f
                        mins >= 45 -> 0.72f
                        mins >= 15 -> 0.45f
                        mins > 0 -> 0.25f
                        else -> 0.08f
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (mins > 0) MaterialTheme.colorScheme.primary.copy(alpha = alpha)
                                    else MaterialTheme.colorScheme.surfaceContainerHigh
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (mins > 0) {
                                Text(
                                    text = "${mins}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (alpha > 0.5f) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onBackground
                                )
                            }
                        }
                        Text(
                            text = sdfLabel.format(date).take(2),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Top Distracting Apps
        OledCard {
            Text(strings.topDistractions, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            if (usage.topApps.isEmpty()) {
                Text(
                    text = strings.noUsageYet,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val maxAppMin = (usage.topApps.maxOfOrNull { it.minutesToday } ?: 1).coerceAtLeast(1)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    usage.topApps.forEach { app ->
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(app.appLabel, style = MaterialTheme.typography.bodyLarge)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${app.minutesToday} ${strings.minutesUnit}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { (app.minutesToday.toFloat() / maxAppMin.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(100.dp)),
                                color = MaterialTheme.colorScheme.secondary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}
