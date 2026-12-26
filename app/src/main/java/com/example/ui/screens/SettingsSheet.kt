package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.UserProfile
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    profile: UserProfile?,
    userEmail: String?,
    selectedLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onUpdateGoalMinutes: (Long) -> Unit,
    onUpdateStrictDefault: (Boolean) -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var goalSlider by remember(profile?.dailyGoalMinutes) {
        mutableFloatStateOf((profile?.dailyGoalMinutes ?: 120L).toFloat())
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(strings.settingsTitle, style = MaterialTheme.typography.headlineMedium)

            OledCard {
                Text(profile?.displayName ?: "Focus Seeker", style = MaterialTheme.typography.titleLarge)
                if (!userEmail.isNullOrBlank()) {
                    Text(userEmail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.CloudDone, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text(strings.cloudSynced, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }

            // Language Switcher
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(strings.languageLabel, style = MaterialTheme.typography.titleMedium)
                LanguagePillRow(selected = selectedLanguage, onSelect = onSelectLanguage)
            }

            // Daily Goal Slider
            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(strings.dailyGoalLabel, style = MaterialTheme.typography.titleMedium)
                    Text("${goalSlider.toInt()} ${strings.minutesUnit}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = goalSlider,
                    onValueChange = { goalSlider = it },
                    onValueChangeFinished = { onUpdateGoalMinutes(goalSlider.toLong()) },
                    valueRange = 30f..480f,
                    modifier = Modifier.testTag("settings_goal_slider")
                )
            }

            // Default Strict Mode
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.strictDefaultLabel, style = MaterialTheme.typography.titleMedium)
                Switch(
                    checked = profile?.strictModeDefault ?: false,
                    onCheckedChange = onUpdateStrictDefault,
                    modifier = Modifier.testTag("settings_strict_switch")
                )
            }

            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("sign_out_button"),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.signOut)
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}
