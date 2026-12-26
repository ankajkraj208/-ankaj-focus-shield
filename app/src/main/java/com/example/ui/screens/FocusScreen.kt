package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.audio.AmbientSound
import com.example.data.DailyStat
import com.example.data.FocusMode
import com.example.data.UserProfile
import com.example.i18n.LocalAppStrings
import com.example.ui.viewmodel.AnkajViewModel
import com.example.ui.viewmodel.TimerState

private val SUBJECT_PRESETS = listOf("Deep Work", "Physics", "Math", "Coding", "Reading", "Revision")

@Composable
fun FocusScreen(
    timer: TimerState,
    profile: UserProfile?,
    todayStat: DailyStat?,
    blockedCount: Int,
    onSelectMode: (FocusMode) -> Unit,
    onAdjustMinutes: (Int) -> Unit,
    onSelectSubject: (String) -> Unit,
    onToggleShield: () -> Unit,
    onSelectSound: (AmbientSound) -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onReset: () -> Unit,
    onFinishSave: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val todayMinutes = (todayStat?.focusMinutes ?: 0L).toInt()
    val goalMinutes = (profile?.dailyGoalMinutes ?: 120L).toInt().coerceAtLeast(10)
    val goalRatio = (todayMinutes.toFloat() / goalMinutes.toFloat()).coerceIn(0f, 1f)
    val streak = (profile?.currentStreak ?: 0L).toInt()

    val isStrict = timer.mode == FocusMode.STRICT
    val accentColor = when {
        isStrict -> MaterialTheme.colorScheme.error
        timer.isRunning -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
    }

    val rawProgress = when {
        timer.mode == FocusMode.STOPWATCH -> ((timer.elapsedSeconds % 3600) / 3600f)
        timer.plannedMinutes <= 0 -> 0f
        else -> 1f - (timer.remainingSeconds.toFloat() / (timer.plannedMinutes * 60f))
    }.coerceIn(0f, 1f)

    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 550),
        label = "timerRing"
    )

    val pulseTransition = rememberInfiniteTransition(label = "haloPulse")
    val haloAlpha by pulseTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "haloAlpha"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Shield Armed Status Chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(100.dp),
                color = if (timer.shieldArmed) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (timer.shieldArmed) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .clickable(onClick = onToggleShield)
                    .testTag("shield_quick_toggle")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = if (timer.shieldArmed) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (timer.shieldArmed) strings.shieldArmed else strings.shieldOff,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (timer.shieldArmed) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Streak chip
            Surface(
                shape = RoundedCornerShape(100.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.LocalFireDepartment,
                        contentDescription = strings.streakLabel,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "$streak${strings.daysUnit}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Mode Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val modes = listOf(
                FocusMode.POMODORO to strings.modePomodoro,
                FocusMode.FOCUS to strings.modeFocus,
                FocusMode.STRICT to strings.modeStrict,
                FocusMode.STOPWATCH to strings.modeStopwatch
            )
            modes.forEach { (mode, label) ->
                val active = timer.mode == mode
                val chipColor = if (mode == FocusMode.STRICT && active) MaterialTheme.colorScheme.errorContainer
                else if (active) MaterialTheme.colorScheme.surfaceContainerHigh
                else Color.Transparent
                val chipBorder = if (mode == FocusMode.STRICT && active) MaterialTheme.colorScheme.error
                else if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline
                val textColor = if (mode == FocusMode.STRICT && active) MaterialTheme.colorScheme.error
                else if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant

                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = chipColor,
                    border = BorderStroke(1.dp, chipBorder),
                    modifier = Modifier
                        .clickable(enabled = !timer.isRunning) { onSelectMode(mode) }
                        .testTag("mode_pill_${mode.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (mode == FocusMode.STRICT) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(label, style = MaterialTheme.typography.labelLarge, color = textColor)
                    }
                }
            }
        }

        AnimatedVisibility(visible = isStrict && timer.isRunning) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
            ) {
                Text(
                    text = strings.strictActiveBanner,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        // Hero OLED Timer Dial
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(276.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (timer.isRunning) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = haloAlpha),
                                Color.Transparent
                            )
                        )
                    )
                }
                val outerStroke = 1.dp.toPx()
                drawCircle(
                    color = Color.White.copy(alpha = 0.08f),
                    radius = size.minDimension / 2f - 10.dp.toPx(),
                    style = Stroke(width = outerStroke)
                )
                val ringStroke = 5.dp.toPx()
                val ringInset = 24.dp.toPx()
                drawCircle(
                    color = Color.White.copy(alpha = 0.07f),
                    radius = (size.minDimension - ringInset * 2) / 2f,
                    style = Stroke(width = ringStroke)
                )
                drawArc(
                    color = accentColor,
                    startAngle = -90f,
                    sweepAngle = animatedProgress * 360f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(ringInset, ringInset),
                    size = androidx.compose.ui.geometry.Size(
                        size.width - ringInset * 2,
                        size.height - ringInset * 2
                    ),
                    style = Stroke(width = ringStroke, cap = StrokeCap.Round)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = timer.subject.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                val displayedSec = if (timer.mode == FocusMode.STOPWATCH) timer.elapsedSeconds
                else timer.remainingSeconds
                Text(
                    text = AnkajViewModel.formatSeconds(displayedSec),
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.testTag("timer_display")
                )
                if (!timer.isRunning && timer.mode != FocusMode.STOPWATCH) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { onAdjustMinutes(timer.plannedMinutes - 5) },
                            modifier = Modifier.testTag("timer_minus_5")
                        ) {
                            Icon(
                                Icons.Filled.Remove,
                                contentDescription = "-5 min",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = "${timer.plannedMinutes} ${strings.minutesUnit}",
                            style = MaterialTheme.typography.labelMedium,
                            color = accentColor
                        )
                        IconButton(
                            onClick = { onAdjustMinutes(timer.plannedMinutes + 5) },
                            modifier = Modifier.testTag("timer_plus_5")
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = "+5 min",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        // Primary Timer Controls
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (timer.hasStarted && !timer.isRunning) {
                OutlinedIconButton(
                    onClick = onReset,
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("timer_reset_button"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = strings.reset,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Button(
                onClick = { if (timer.isRunning) onPause() else onStart() },
                shape = RoundedCornerShape(100.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = if (isStrict) MaterialTheme.colorScheme.onError
                    else MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .height(56.dp)
                    .testTag("timer_primary_button")
            ) {
                Icon(
                    imageVector = if (timer.isRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        timer.isRunning -> strings.pause
                        timer.hasStarted -> strings.resume
                        else -> strings.start
                    },
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(end = 6.dp)
                )
            }

            if (timer.hasStarted && timer.elapsedSeconds >= 10) {
                OutlinedIconButton(
                    onClick = { onFinishSave(strings.sessionSavedToast) },
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("timer_save_button"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = strings.finish,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        // Subject Tag Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SUBJECT_PRESETS.forEach { subj ->
                val selected = timer.subject == subj
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier.clickable { onSelectSubject(subj) }
                ) {
                    Text(
                        text = subj,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Ambient Audio Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val sounds = listOf(
                Triple(AmbientSound.OFF, strings.soundOff, Icons.Outlined.VolumeOff),
                Triple(AmbientSound.RAIN, strings.soundRain, Icons.Filled.WaterDrop),
                Triple(AmbientSound.BROWN_NOISE, strings.soundBrown, Icons.Filled.GraphicEq)
            )
            sounds.forEach { (sound, label, icon) ->
                val active = timer.ambientSound == sound
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelectSound(sound) }
                        .testTag("sound_${sound.name.lowercase()}"),
                    shape = MaterialTheme.shapes.medium,
                    color = if (active) MaterialTheme.colorScheme.surfaceContainerHigh
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.outline
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) MaterialTheme.colorScheme.onBackground
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // Today's Pulse Summary Card
        OledCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Timer,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(strings.focusGoalProgress, style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "$todayMinutes / $goalMinutes ${strings.minutesUnit}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { goalRatio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(100.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PulseMetric(value = "${todayMinutes}m", label = strings.todayFocus, tint = MaterialTheme.colorScheme.primary)
                PulseMetric(value = "${streak}${strings.daysUnit}", label = strings.streakLabel, tint = MaterialTheme.colorScheme.secondary)
                PulseMetric(value = "$blockedCount", label = strings.blockedLabel, tint = MaterialTheme.colorScheme.tertiary)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PulseMetric(value: String, label: String, tint: Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = tint)
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
