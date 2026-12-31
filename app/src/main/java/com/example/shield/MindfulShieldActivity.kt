package com.example.shield

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.MainActivity
import com.example.data.LanguagePreferences
import com.example.i18n.AppLanguage
import com.example.i18n.stringsFor
import com.example.ui.theme.AnkajTheme
import kotlinx.coroutines.delay

class MindfulShieldActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ShieldRuleCache.init(applicationContext)

        val blockedPkg = intent.getStringExtra(EXTRA_PKG).orEmpty()
        val blockedLabel = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { "Distraction App" }
        val isStrict = intent.getBooleanExtra(EXTRA_STRICT, ShieldRuleCache.isStrictCurrentlyEffective())
        val reason = intent.getStringExtra(EXTRA_REASON).orEmpty()
        val blockedCount = intent.getIntExtra(EXTRA_BLOCKED_COUNT, ShieldRuleCache.blockedTodayCount.value)

        val prefs = LanguagePreferences(applicationContext)

        setContent {
            val lang by prefs.languageFlow.collectAsState(initial = AppLanguage.EN)
            val strings = stringsFor(lang)
            val returnToAnkajAction = {
                val homeIntent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(homeIntent)
                finish()
            }

            // Intercept Back button so user can never sneak back into the blocked app
            BackHandler {
                returnToAnkajAction()
            }

            AnkajTheme {
                GoalPopupShieldScreen(
                    appLabel = blockedLabel,
                    isStrict = isStrict,
                    reason = reason,
                    goalText = ShieldRuleCache.activeGoalText,
                    subject = ShieldRuleCache.activeSubject,
                    dailyGoalMinutes = ShieldRuleCache.dailyGoalMinutes,
                    todayFocusMinutes = ShieldRuleCache.todayFocusMinutes,
                    streakDays = ShieldRuleCache.streakDays,
                    strictEndMs = ShieldRuleCache.strictEndTimestampMs,
                    blockedCount = blockedCount,
                    title = if (isStrict) strings.strictBlockTitle else strings.mindfulPauseTitle,
                    body = if (isStrict) strings.strictBlockBody else strings.mindfulPauseBody,
                    returnText = strings.returnToAnkaj,
                    continueText = strings.continueAnyway,
                    onReturnToFocus = returnToAnkajAction,
                    onContinue = {
                        if (blockedPkg.isNotBlank() && !isStrict) {
                            ShieldRuleCache.grantTempAllowance(blockedPkg, 120_000L)
                        }
                        finish()
                    }
                )
            }
        }
    }

    companion object {
        const val EXTRA_PKG = "extra_pkg"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_STRICT = "extra_strict"
        const val EXTRA_REASON = "extra_reason"
        const val EXTRA_BLOCKED_COUNT = "extra_blocked_count"
    }
}

@Composable
private fun GoalPopupShieldScreen(
    appLabel: String,
    isStrict: Boolean,
    reason: String,
    goalText: String,
    subject: String,
    dailyGoalMinutes: Int,
    todayFocusMinutes: Int,
    streakDays: Int,
    strictEndMs: Long,
    blockedCount: Int,
    title: String,
    body: String,
    returnText: String,
    continueText: String,
    onReturnToFocus: () -> Unit,
    onContinue: () -> Unit
) {
    var remainingBreathSec by remember { mutableIntStateOf(if (isStrict) 0 else 5) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(isStrict, strictEndMs) {
        while (true) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
            if (!isStrict && remainingBreathSec > 0) {
                remainingBreathSec--
            }
        }
    }

    val ringProgress by animateFloatAsState(
        targetValue = if (isStrict) 1f else (5 - remainingBreathSec) / 5f,
        animationSpec = tween(durationMillis = 700),
        label = "goalShieldRing"
    )
    val accent = if (isStrict) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val goalRatio = (todayFocusMinutes.toFloat() / dailyGoalMinutes.coerceAtLeast(10).toFloat()).coerceIn(0f, 1f)
    val strictLeftSec = if (strictEndMs > nowMs) ((strictEndMs - nowMs) / 1000L).toInt() else 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.98f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(22.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.5.dp, accent.copy(alpha = 0.55f))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Blocked Badge
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isStrict) Icons.Filled.Lock else Icons.Filled.Shield,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (reason == "daily_limit") "$appLabel · Limit Reached"
                            else "$appLabel · Guard Active",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))

                // Ring / Lock Visual
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(104.dp)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val sw = 5.dp.toPx()
                        drawCircle(color = accent.copy(alpha = 0.14f), style = Stroke(width = sw))
                        drawArc(
                            color = accent,
                            startAngle = -90f,
                            sweepAngle = ringProgress * 360f,
                            useCenter = false,
                            style = Stroke(width = sw, cap = StrokeCap.Round)
                        )
                    }
                    if (isStrict || remainingBreathSec == 0) {
                        Icon(
                            imageVector = if (isStrict) Icons.Filled.Lock else Icons.Filled.SelfImprovement,
                            contentDescription = title,
                            tint = accent,
                            modifier = Modifier.size(36.dp)
                        )
                    } else {
                        Text(
                            text = remainingBreathSec.toString(),
                            style = MaterialTheme.typography.headlineLarge,
                            color = accent
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(20.dp))

                // YOUR ACTIVE GOAL Highlight Box
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Flag,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "YOUR GOAL · ${subject.uppercase()}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = goalText,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        LinearProgressIndicator(
                            progress = { goalRatio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(100.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "$todayFocusMinutes / $dailyGoalMinutes min today",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Filled.LocalFireDepartment,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "${streakDays}d streak",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (strictLeftSec > 0) {
                            val m = strictLeftSec / 60
                            val s = strictLeftSec % 60
                            "Strict left: %02d:%02d".format(m, s)
                        } else if (isStrict) "Strict Lock Active" else "Mindful Shield",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Blocked today: $blockedCount",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }

                Spacer(Modifier.height(22.dp))

                Button(
                    onClick = onReturnToFocus,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("shield_return_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(returnText, style = MaterialTheme.typography.labelLarge)
                }

                if (!isStrict) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = onContinue,
                        enabled = remainingBreathSec == 0,
                        modifier = Modifier.testTag("shield_continue_button")
                    ) {
                        Text(
                            text = if (remainingBreathSec > 0) "$continueText (${remainingBreathSec}s)" else continueText,
                            color = if (remainingBreathSec == 0) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.outline
                        )
                    }
                } else if (strictEndMs > nowMs) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Locked until timer ends · Only 2-min emergency pause inside Ankaj Shield",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
