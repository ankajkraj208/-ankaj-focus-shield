package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.RoomMember
import com.example.data.RoomPulse
import com.example.data.RoomVisibility
import com.example.data.StudyRoom
import com.example.i18n.LocalAppStrings

@Composable
fun StudyRoomsScreen(
    publicRooms: List<StudyRoom>,
    myRooms: List<StudyRoom>,
    selectedRoom: StudyRoom?,
    members: List<RoomMember>,
    pulses: List<RoomPulse>,
    busy: Boolean,
    onSelectRoom: (StudyRoom?) -> Unit,
    onCreateRoom: (String, String, RoomVisibility) -> Unit,
    onJoinByCode: (String) -> Unit,
    onJoinPublicRoom: (StudyRoom) -> Unit,
    onLeaveRoom: () -> Unit,
    onSendPulse: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (selectedRoom != null) {
        BackHandler { onSelectRoom(null) }
        ActiveRoomView(
            room = selectedRoom,
            members = members,
            pulses = pulses,
            onBack = { onSelectRoom(null) },
            onLeave = onLeaveRoom,
            onSendPulse = onSendPulse,
            modifier = modifier
        )
        return
    }

    val strings = LocalAppStrings.current
    var showCreate by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }
    var tabMyRooms by remember { mutableStateOf(false) }

    val displayed = if (tabMyRooms) myRooms else publicRooms

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(strings.roomsTitle, style = MaterialTheme.typography.headlineLarge)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { showCreate = true },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("create_room_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.createRoom)
            }
            OutlinedButton(
                onClick = { showJoin = true },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("join_room_code_button")
            ) {
                Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(strings.joinByCode)
            }
        }

        // Public / My Rooms Toggle
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to strings.publicRooms, true to strings.myRooms).forEach { (isMine, label) ->
                val active = tabMyRooms == isMine
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = if (active) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        if (active) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier.clickable { tabMyRooms = isMine }
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                    )
                }
            }
        }

        if (busy) {
            Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
            }
        }

        if (displayed.isEmpty()) {
            OledCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Filled.Groups,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        strings.noRoomsYet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            displayed.forEach { room ->
                OledCard(
                    onClick = { onJoinPublicRoom(room) },
                    modifier = Modifier.testTag("room_card_${room.inviteCode}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.tertiary)
                                )
                                Text(room.title, style = MaterialTheme.typography.titleLarge)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${room.subject} · ${room.memberCount} ${strings.membersLabel}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                room.inviteCode,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showCreate) {
        var title by remember { mutableStateOf("") }
        var subject by remember { mutableStateOf("JEE / Deep Work") }
        var visibility by remember { mutableStateOf(RoomVisibility.PUBLIC) }

        AlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text(strings.createRoom) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.take(50) },
                        label = { Text(strings.roomTitleHint) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("room_title_input")
                    )
                    OutlinedTextField(
                        value = subject,
                        onValueChange = { subject = it.take(30) },
                        label = { Text(strings.subjectLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            Triple(RoomVisibility.PUBLIC, "Public", Icons.Filled.Public),
                            Triple(RoomVisibility.PRIVATE, "Private", Icons.Filled.Lock)
                        ).forEach { (vis, lbl, icon) ->
                            val active = visibility == vis
                            Surface(
                                modifier = Modifier.weight(1f).clickable { visibility = vis },
                                shape = MaterialTheme.shapes.small,
                                color = if (active) MaterialTheme.colorScheme.tertiaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(
                                    1.dp,
                                    if (active) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(lbl, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateRoom(title, subject, visibility)
                        showCreate = false
                    }
                ) {
                    Text(strings.createRoom)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showJoin) {
        var code by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showJoin = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text(strings.joinByCode) },
            text = {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.uppercase().take(6) },
                    label = { Text(strings.enterCodeHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("join_code_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onJoinByCode(code)
                        showJoin = false
                    },
                    enabled = code.length == 6
                ) {
                    Text(strings.joinBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = { showJoin = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun ActiveRoomView(
    room: StudyRoom,
    members: List<RoomMember>,
    pulses: List<RoomPulse>,
    onBack: () -> Unit,
    onLeave: () -> Unit,
    onSendPulse: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("room_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text(room.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${room.subject} · ${strings.inviteCodeLabel}: ${room.inviteCode}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
            TextButton(onClick = onLeave) {
                Text(strings.leaveRoom, color = MaterialTheme.colorScheme.error)
            }
        }

        // Quick Silent Pulse Nudges
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onSendPulse(strings.pulseNudge1) },
                modifier = Modifier.weight(1f).testTag("pulse_nudge_1")
            ) {
                Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(strings.pulseNudge1, maxLines = 1)
            }
            OutlinedButton(
                onClick = { onSendPulse(strings.pulseNudge2) },
                modifier = Modifier.weight(1f).testTag("pulse_nudge_2")
            ) {
                Text(strings.pulseNudge2, maxLines = 1)
            }
        }

        // Leaderboard / Roster
        OledCard {
            Text(strings.leaderboardTitle, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            if (members.isEmpty()) {
                Text("Waiting for members...", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    members.forEachIndexed { idx, member ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "#${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (idx == 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Column {
                                    Text(member.displayName, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "${member.activeSubject} · ${if (member.status == "FOCUSING") strings.focusingStatus else strings.breakStatus}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.LocalFireDepartment, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(14.dp))
                                Text("${member.streakCount}${strings.daysUnit}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                                Text("${member.todayFocusMinutes}m", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onBackground)
                            }
                        }
                    }
                }
            }
        }

        // Live Silent Pulses Feed
        OledCard {
            Text(strings.sendPulse, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            if (pulses.isEmpty()) {
                Text("No pulses yet — send a quiet boost!", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pulses.forEach { pulse ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.tertiary)
                            )
                            Text(
                                text = "${pulse.senderName}: ",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = pulse.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }
            }
        }
    }
}
