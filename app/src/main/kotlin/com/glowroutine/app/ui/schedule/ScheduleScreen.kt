package com.glowroutine.app.ui.schedule

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.glowroutine.app.data.model.AlertMode
import com.glowroutine.app.data.model.DailyTaskPolicy
import com.glowroutine.app.data.model.RoutineSchedule
import com.glowroutine.app.data.model.RoutineSlot
import com.glowroutine.app.notifications.SoundCatalogue
import com.glowroutine.app.notifications.SoundOption
import com.glowroutine.app.notifications.SoundPreviewPlayer
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun ScheduleScreen(
    schedules: Map<RoutineSlot, RoutineSchedule>,
    bedtimeReminderEnabled: Boolean = false,
    onToggleBedtimeReminder: (Boolean) -> Unit = {},
    onSaveSchedule: (RoutineSchedule) -> Unit,
    onImportCustomAlarm: (RoutineSchedule, Uri, (Boolean) -> Unit) -> Unit = { _, _, _ -> },
    onTestAlarmOrNotification: (RoutineSlot, AlertMode) -> Unit,
    onTestFollowUp: (RoutineSlot, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var editingSlot by remember { mutableStateOf<RoutineSlot?>(null) }
    var pickingAlarmSoundSlot by remember { mutableStateOf<RoutineSlot?>(null) }
    var pickingNotifSoundSlot by remember { mutableStateOf<RoutineSlot?>(null) }
    var pendingCustomAudioSchedule by remember { mutableStateOf<RoutineSchedule?>(null) }

    val previewPlayer = remember { SoundPreviewPlayer(context) }
    var playingPreviewId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { previewPlayer.stop() }
    }

    val customAudioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val target = pendingCustomAudioSchedule
        pendingCustomAudioSchedule = null
        if (uri != null && target != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            onImportCustomAlarm(target, uri) { success ->
                val message = if (success) {
                    "Custom alarm ringtone saved!"
                } else {
                    "Could not read that audio file. Please pick another MP3/M4A/WAV."
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val alarmManager = remember { context.getSystemService(Context.ALARM_SERVICE) as AlarmManager }
    val notificationManager = remember {
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }
    val powerManager = remember { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    val alarmMaxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1) }
    val notifMaxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION).coerceAtLeast(1) }

    var alarmVolume by remember {
        mutableIntStateOf(audioManager.getStreamVolume(AudioManager.STREAM_ALARM))
    }
    var notifVolume by remember {
        mutableIntStateOf(audioManager.getStreamVolume(AudioManager.STREAM_NOTIFICATION))
    }
    var ringerMode by remember { mutableIntStateOf(audioManager.ringerMode) }

    fun refreshVolumes() {
        alarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        notifVolume = audioManager.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
        ringerMode = audioManager.ringerMode
    }

    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refreshVolumes()
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.System.CONTENT_URI,
            true,
            observer,
        )
        onDispose {
            context.contentResolver.unregisterContentObserver(observer)
        }
    }

    fun checkNotificationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun checkExactAlarms(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

    fun checkOverlayPermission(): Boolean = Settings.canDrawOverlays(context)

    fun checkFullScreenIntentPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            notificationManager.canUseFullScreenIntent()
        } else {
            true
        }

    fun checkBatteryUnrestricted(): Boolean =
        powerManager.isIgnoringBatteryOptimizations(context.packageName)

    var hasNotificationPermission by remember { mutableStateOf(checkNotificationPermission()) }
    var canExactAlarms by remember { mutableStateOf(checkExactAlarms()) }
    var canDrawOverlays by remember { mutableStateOf(checkOverlayPermission()) }
    var canFullScreenIntent by remember { mutableStateOf(checkFullScreenIntentPermission()) }
    var isBatteryUnrestricted by remember { mutableStateOf(checkBatteryUnrestricted()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationPermission = checkNotificationPermission()
                canExactAlarms = checkExactAlarms()
                canDrawOverlays = checkOverlayPermission()
                canFullScreenIntent = checkFullScreenIntentPermission()
                isBatteryUnrestricted = checkBatteryUnrestricted()
                refreshVolumes()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    val needsPermissions = !hasNotificationPermission ||
        !canExactAlarms ||
        !canDrawOverlays ||
        !canFullScreenIntent ||
        !isBatteryUnrestricted

    fun openPackageSettings(action: String, fallbackAction: String? = null) {
        val uri = Uri.parse("package:${context.packageName}")
        val opened = runCatching {
            context.startActivity(Intent(action, uri))
        }.isSuccess
        if (!opened && fallbackAction != null) {
            runCatching { context.startActivity(Intent(fallbackAction)) }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF6F2F6)),
        contentPadding = PaddingValues(bottom = 104.dp),
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFFC9658F), Color(0xFFA87AB8), Color(0xFF7C80B8))
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Column {
                    Text(
                        text = "Reminders & Alarms",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Set your skincare times & choose Alarm or Notification",
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 12.5.sp,
                    )
                }
            }
        }

        if (needsPermissions) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Permissions Required for Reliable Alarms",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color(0xFF92400E),
                        )
                        Text(
                            text = "Enable these so alarms ring when the app is closed and pop up over other apps.",
                            fontSize = 12.sp,
                            color = Color(0xFF92400E).copy(alpha = 0.9f),
                        )
                        if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            Button(
                                onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
                            ) {
                                Text("Enable Notifications")
                            }
                        }
                        if (!canDrawOverlays) {
                            Button(
                                onClick = {
                                    openPackageSettings(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9658F)),
                            ) {
                                Text("Allow Display Over Other Apps")
                            }
                        }
                        if (!canFullScreenIntent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            OutlinedButton(
                                onClick = {
                                    openPackageSettings(
                                        Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                                        Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                                    )
                                },
                            ) {
                                Text("Allow Full-Screen Lock-Screen Alarm")
                            }
                        }
                        if (!canExactAlarms && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            OutlinedButton(
                                onClick = {
                                    openPackageSettings(
                                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                    )
                                },
                            ) {
                                Text("Allow Exact Alarms")
                            }
                        }
                        if (!isBatteryUnrestricted) {
                            OutlinedButton(
                                onClick = {
                                    openPackageSettings(
                                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                        Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                                    )
                                },
                            ) {
                                Text("Allow Background Running (Unrestricted Battery)")
                            }
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(10.dp))
            VolumeControlsCard(
                alarmVolume = alarmVolume,
                alarmMaxVolume = alarmMaxVolume,
                notifVolume = notifVolume,
                notifMaxVolume = notifMaxVolume,
                isPhoneMuted = ringerMode != AudioManager.RINGER_MODE_NORMAL,
                onAlarmVolumeChange = { newStep ->
                    alarmVolume = newStep
                    runCatching {
                        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, newStep, 0)
                    }.onFailure {
                        refreshVolumes()
                    }
                },
                onNotifVolumeChange = { newStep ->
                    notifVolume = newStep
                    val updated = runCatching {
                        audioManager.setStreamVolume(AudioManager.STREAM_NOTIFICATION, newStep, 0)
                    }.isSuccess
                    if (!updated) {
                        Toast.makeText(
                            context,
                            "Unmute Do Not Disturb to change notification volume.",
                            Toast.LENGTH_SHORT,
                        ).show()
                        refreshVolumes()
                    } else {
                        ringerMode = audioManager.ringerMode
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
        }

        item {
            RoutineSlot.entries.forEach { slot ->
                val sched = schedules[slot] ?: RoutineSchedule(
                    slot = slot,
                    hour = slot.defaultHour,
                    minute = slot.defaultMinute,
                    enabled = true,
                    alertMode = if (slot == RoutineSlot.MIDDAY) AlertMode.NOTIFICATION else AlertMode.ALARM,
                )
                ScheduleCard(
                    schedule = sched,
                    onToggleEnabled = { enabled -> onSaveSchedule(sched.copy(enabled = enabled)) },
                    onChangeMode = { mode -> onSaveSchedule(sched.copy(alertMode = mode)) },
                    onPickTime = { editingSlot = slot },
                    onPickAlarmSound = { pickingAlarmSoundSlot = slot },
                    onPickNotificationSound = { pickingNotifSoundSlot = slot },
                    onTest = { onTestAlarmOrNotification(slot, sched.alertMode) },
                )
                Spacer(Modifier.height(10.dp))
            }
        }

        item {
            val morningSched = schedules[RoutineSlot.MORNING] ?: RoutineSchedule(
                slot = RoutineSlot.MORNING,
                hour = RoutineSlot.MORNING.defaultHour,
                minute = RoutineSlot.MORNING.defaultMinute,
                enabled = true,
                alertMode = AlertMode.ALARM,
            )
            val wakeTime = LocalTime.of(morningSched.hour, morningSched.minute)
            val targetBedtime = DailyTaskPolicy.computeTargetBedtime(morningSched.hour, morningSched.minute)
            val windDownTime = DailyTaskPolicy.computeWindDownTime(morningSched.hour, morningSched.minute)

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFDF2F8)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bedtime,
                                    contentDescription = null,
                                    tint = Color(0xFFC9658F),
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "8-Hour Sleep Priority",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Color(0xFF1E293B),
                                )
                                Text(
                                    text = "Target bedtime: ${DailyTaskPolicy.formatTime(targetBedtime)} (for ${DailyTaskPolicy.formatTime(wakeTime)} wake-up)",
                                    fontSize = 11.5.sp,
                                    color = Color(0xFFA84D76),
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        Switch(
                            checked = bedtimeReminderEnabled,
                            onCheckedChange = onToggleBedtimeReminder,
                            enabled = morningSched.enabled,
                            colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFFC9658F)),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (morningSched.enabled) {
                            "Optional wind-down notification at ${DailyTaskPolicy.formatTime(windDownTime)} (30 min before bedtime) using your Evening notification tune & volume."
                        } else {
                            "Enable your Morning alarm to activate the bedtime wind-down reminder."
                        },
                        fontSize = 12.sp,
                        color = Color(0xFF475569),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "15-Minute Smart Follow-Ups (Max 4×)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color(0xFF1E293B),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "If you turn off the alarm or dismiss the reminder without checking all boxes, Gloxy sends up to 4 distinct follow-up notifications every 15 minutes (+15m, +30m, +45m, +60m). Checking the final box immediately cancels all remaining reminders.",
                        fontSize = 12.5.sp,
                        color = Color(0xFF475569),
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { onTestFollowUp(RoutineSlot.MORNING, 1) },
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("Preview 15-Min Reminder Notification")
                    }
                }
            }
        }
    }

    editingSlot?.let { slot ->
        val current = schedules[slot] ?: RoutineSchedule(
            slot = slot,
            hour = slot.defaultHour,
            minute = slot.defaultMinute,
            enabled = true,
            alertMode = AlertMode.ALARM,
        )
        TimePickerModal(
            title = "When do you want ${slot.title.lowercase()} skincare?",
            initialHour = current.hour,
            initialMinute = current.minute,
            onDismiss = { editingSlot = null },
            onConfirm = { h, m ->
                onSaveSchedule(current.copy(hour = h, minute = m, enabled = true))
                editingSlot = null
            },
        )
    }

    pickingAlarmSoundSlot?.let { slot ->
        val current = schedules[slot] ?: RoutineSchedule(
            slot = slot,
            hour = slot.defaultHour,
            minute = slot.defaultMinute,
            enabled = true,
            alertMode = AlertMode.ALARM,
        )
        AlarmSoundPickerDialog(
            schedule = current,
            playingId = playingPreviewId,
            onTogglePreview = { id, uri ->
                if (playingPreviewId == id) {
                    previewPlayer.stop()
                    playingPreviewId = null
                } else {
                    playingPreviewId = id
                    previewPlayer.play(id = id, uri = uri, isAlarm = true) {
                        if (playingPreviewId == id) playingPreviewId = null
                    }
                }
            },
            onSelectAlarm = { soundId ->
                onSaveSchedule(current.copy(alarmSoundId = soundId))
            },
            onPickCustomFile = {
                previewPlayer.stop()
                playingPreviewId = null
                pendingCustomAudioSchedule = current
                customAudioLauncher.launch(arrayOf("audio/*"))
            },
            onDismiss = {
                previewPlayer.stop()
                playingPreviewId = null
                pickingAlarmSoundSlot = null
            },
        )
    }

    pickingNotifSoundSlot?.let { slot ->
        val current = schedules[slot] ?: RoutineSchedule(
            slot = slot,
            hour = slot.defaultHour,
            minute = slot.defaultMinute,
            enabled = true,
            alertMode = if (slot == RoutineSlot.MIDDAY) AlertMode.NOTIFICATION else AlertMode.ALARM,
        )
        NotificationTunePickerDialog(
            selectedId = current.notificationSoundId,
            playingId = playingPreviewId,
            onTogglePreview = { id, uri ->
                if (playingPreviewId == id) {
                    previewPlayer.stop()
                    playingPreviewId = null
                } else {
                    playingPreviewId = id
                    previewPlayer.play(id = id, uri = uri, isAlarm = false) {
                        if (playingPreviewId == id) playingPreviewId = null
                    }
                }
            },
            onSelectTune = { tuneId ->
                onSaveSchedule(current.copy(notificationSoundId = tuneId))
            },
            onDismiss = {
                previewPlayer.stop()
                playingPreviewId = null
                pickingNotifSoundSlot = null
            },
        )
    }
}

@Composable
private fun VolumeControlsCard(
    alarmVolume: Int,
    alarmMaxVolume: Int,
    notifVolume: Int,
    notifMaxVolume: Int,
    isPhoneMuted: Boolean,
    onAlarmVolumeChange: (Int) -> Unit,
    onNotifVolumeChange: (Int) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Sound Volumes",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color(0xFF1E293B),
            )

            VolumeSliderRow(
                label = "Alarm Volume",
                helper = if (alarmVolume == 0) "Muted — will vibrate only" else "Bypasses Silent & Vibrate mode",
                icon = Icons.Rounded.Alarm,
                accentColor = Color(0xFFC9658F),
                volume = alarmVolume,
                maxVolume = alarmMaxVolume,
                onVolumeChange = onAlarmVolumeChange,
            )

            HorizontalDivider(thickness = 0.7.dp, color = Color(0xFFF1EFF5))

            VolumeSliderRow(
                label = "Notification Volume",
                helper = when {
                    isPhoneMuted -> "Phone is on Silent/Vibrate"
                    notifVolume == 0 -> "Muted — reminders won't play sound"
                    else -> "Used for reminders & 15-min follow-ups"
                },
                icon = Icons.Rounded.NotificationsActive,
                accentColor = Color(0xFF6B70AE),
                volume = notifVolume,
                maxVolume = notifMaxVolume,
                onVolumeChange = onNotifVolumeChange,
            )
        }
    }
}

@Composable
private fun VolumeSliderRow(
    label: String,
    helper: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    volume: Int,
    maxVolume: Int,
    onVolumeChange: (Int) -> Unit,
) {
    val percent = ((volume.toFloat() / maxVolume.coerceAtLeast(1).toFloat()) * 100).toInt()
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(17.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1E293B),
                )
                Text(
                    text = helper,
                    fontSize = 11.sp,
                    color = Color(0xFF64748B),
                )
            }
            Text(
                text = if (volume == 0) "Muted" else "$percent%",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = accentColor,
            )
        }
        Slider(
            value = volume.toFloat(),
            onValueChange = { raw ->
                val step = kotlin.math.round(raw).toInt().coerceIn(0, maxVolume)
                if (step != volume) onVolumeChange(step)
            },
            valueRange = 0f..maxVolume.toFloat(),
            steps = (maxVolume - 1).coerceAtLeast(0),
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = accentColor.copy(alpha = 0.2f),
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ScheduleCard(
    schedule: RoutineSchedule,
    onToggleEnabled: (Boolean) -> Unit,
    onChangeMode: (AlertMode) -> Unit,
    onPickTime: () -> Unit,
    onPickAlarmSound: () -> Unit,
    onPickNotificationSound: () -> Unit,
    onTest: () -> Unit,
) {
    val timeText = LocalTime.of(schedule.hour, schedule.minute)
        .format(DateTimeFormatter.ofPattern("h:mm a"))
    val label = when (schedule.slot) {
        RoutineSlot.MORNING -> "Morning Skincare"
        RoutineSlot.MIDDAY -> "Midday Sunscreen Reapply"
        RoutineSlot.EVENING -> "Evening Skincare"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = label,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = Color(0xFF1E293B),
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFF6F2F6))
                            .clickable(onClick = onPickTime)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = Color(0xFFA84D76),
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "$timeText  ·  Tap to change",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFA84D76),
                        )
                    }
                }
                Switch(
                    checked = schedule.enabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFFC9658F)),
                )
            }

            if (schedule.enabled) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ModeChip(
                        label = "Notification",
                        icon = Icons.Rounded.NotificationsActive,
                        selected = schedule.alertMode == AlertMode.NOTIFICATION,
                        onClick = { onChangeMode(AlertMode.NOTIFICATION) },
                        modifier = Modifier.weight(1f),
                    )
                    ModeChip(
                        label = "Alarm",
                        icon = Icons.Rounded.Alarm,
                        selected = schedule.alertMode == AlertMode.ALARM,
                        onClick = { onChangeMode(AlertMode.ALARM) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (schedule.alertMode == AlertMode.ALARM) {
                    SoundSelectorRow(
                        label = "Alarm Music",
                        value = SoundCatalogue.alarmDisplayName(schedule),
                        isVoice = false,
                        accentColor = Color(0xFFA84D76),
                        onClick = onPickAlarmSound,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                SoundSelectorRow(
                    label = if (schedule.alertMode == AlertMode.ALARM) "Follow-Up Tune" else "Notification Tune",
                    value = SoundCatalogue.notificationDisplayName(schedule),
                    isVoice = SoundCatalogue.findNotificationTune(schedule.notificationSoundId).isVoice,
                    accentColor = Color(0xFF6B70AE),
                    onClick = onPickNotificationSound,
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onTest, contentPadding = PaddingValues(0.dp)) {
                    Text(
                        text = if (schedule.alertMode == AlertMode.ALARM) {
                            "Test Alarm Ringing Screen"
                        } else {
                            "Test Notification"
                        },
                        color = Color(0xFF6B70AE),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun SoundSelectorRow(
    label: String,
    value: String,
    isVoice: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFF6F2F6))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (isVoice) Icons.Rounded.RecordVoiceOver else Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 11.sp,
                color = Color(0xFF64748B),
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = if (isVoice) "$value  ·  Voice" else value,
                fontSize = 13.sp,
                color = Color(0xFF1E293B),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = accentColor.copy(alpha = 0.14f),
        ) {
            Text(
                text = "Change",
                color = accentColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun AlarmSoundPickerDialog(
    schedule: RoutineSchedule,
    playingId: String?,
    onTogglePreview: (String, Uri) -> Unit,
    onSelectAlarm: (String) -> Unit,
    onPickCustomFile: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val customUri = schedule.customAlarmUri?.let { raw ->
        if (raw.startsWith("/")) Uri.fromFile(File(raw)) else Uri.parse(raw)
    }
    val systemAlarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Choose Alarm Music", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    text = "10 built-in tracks or pick your own ringtone",
                    fontSize = 12.sp,
                    color = Color(0xFF64748B),
                )
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onPickCustomFile),
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFFDF2F8),
                        border = BorderStroke(1.dp, Color(0xFFC9658F).copy(alpha = 0.5f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AudioFile,
                                contentDescription = null,
                                tint = Color(0xFFC9658F),
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Choose Your Own Ringtone",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    color = Color(0xFF9D4B74),
                                )
                                Text(
                                    text = "Pick any MP3, M4A, WAV, or OGG from your phone",
                                    fontSize = 11.sp,
                                    color = Color(0xFF9D4B74).copy(alpha = 0.8f),
                                )
                            }
                        }
                    }
                }

                if (customUri != null) {
                    item {
                        SoundOptionRow(
                            title = schedule.customAlarmName ?: "Custom Ringtone",
                            subtitle = "Your custom audio file",
                            selected = schedule.alarmSoundId == RoutineSchedule.CUSTOM_ALARM_SOUND_ID,
                            isPlaying = playingId == RoutineSchedule.CUSTOM_ALARM_SOUND_ID,
                            isVoice = false,
                            onSelect = { onSelectAlarm(RoutineSchedule.CUSTOM_ALARM_SOUND_ID) },
                            onTogglePlay = {
                                onTogglePreview(RoutineSchedule.CUSTOM_ALARM_SOUND_ID, customUri)
                            },
                        )
                    }
                }

                if (systemAlarmUri != null) {
                    item {
                        SoundOptionRow(
                            title = "Device Default Alarm",
                            subtitle = "Your phone's built-in alarm tone",
                            selected = schedule.alarmSoundId == RoutineSchedule.SYSTEM_ALARM_SOUND_ID,
                            isPlaying = playingId == RoutineSchedule.SYSTEM_ALARM_SOUND_ID,
                            isVoice = false,
                            onSelect = { onSelectAlarm(RoutineSchedule.SYSTEM_ALARM_SOUND_ID) },
                            onTogglePlay = {
                                onTogglePreview(RoutineSchedule.SYSTEM_ALARM_SOUND_ID, systemAlarmUri)
                            },
                        )
                    }
                }

                items(SoundCatalogue.alarmTracks, key = { it.id }) { track ->
                    SoundOptionRow(
                        title = track.title,
                        subtitle = track.subtitle,
                        selected = schedule.alarmSoundId == track.id,
                        isPlaying = playingId == track.id,
                        isVoice = track.isVoice,
                        onSelect = { onSelectAlarm(track.id) },
                        onTogglePlay = {
                            onTogglePreview(track.id, SoundCatalogue.rawUri(context, track.rawResId))
                        },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9658F)),
            ) {
                Text("Done")
            }
        },
    )
}

@Composable
private fun NotificationTunePickerDialog(
    selectedId: String,
    playingId: String?,
    onTogglePreview: (String, Uri) -> Unit,
    onSelectTune: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Choose Notification Tune", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(
                    text = "Used for notifications & 15-minute follow-ups",
                    fontSize = 12.sp,
                    color = Color(0xFF64748B),
                )
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(SoundCatalogue.notificationTunes, key = { it.id }) { tune ->
                    SoundOptionRow(
                        title = tune.title,
                        subtitle = tune.subtitle,
                        selected = selectedId == tune.id,
                        isPlaying = playingId == tune.id,
                        isVoice = tune.isVoice,
                        onSelect = { onSelectTune(tune.id) },
                        onTogglePlay = {
                            onTogglePreview(tune.id, SoundCatalogue.rawUri(context, tune.rawResId))
                        },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6B70AE)),
            ) {
                Text("Done")
            }
        },
    )
}

@Composable
private fun SoundOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    isPlaying: Boolean,
    isVoice: Boolean,
    onSelect: () -> Unit,
    onTogglePlay: () -> Unit,
) {
    val bgColor = if (selected) Color(0xFFFDF2F8) else Color(0xFFF8FAFC)
    val borderColor = if (selected) Color(0xFFC9658F) else Color(0xFFE2E8F0)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (isPlaying) Color(0xFFC9658F) else Color(0xFFE2E8F0).copy(alpha = 0.7f)),
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Stop preview" else "Preview sound",
                    tint = if (isPlaying) Color.White else Color(0xFF334155),
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = title,
                        fontSize = 13.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = Color(0xFF1E293B),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isVoice) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFFC9658F),
                        ) {
                            Text(
                                text = "VOICE",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    color = Color(0xFF64748B),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = Color(0xFFC9658F),
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(20.dp),
                )
            } else {
                Spacer(Modifier.width(28.dp))
            }
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) Color(0xFFC9658F) else Color(0xFFF3F4F6)
    val fg = if (selected) Color.White else Color(0xFF475569)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text = label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerModal(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit,
) {
    val state = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = false,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
        text = { TimePicker(state = state) },
        confirmButton = {
            Button(
                onClick = { onConfirm(state.hour, state.minute) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9658F)),
            ) {
                Text("Save Time")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun OnboardingScheduleDialog(
    onComplete: (Int, Int, AlertMode, Int, Int, AlertMode) -> Unit,
) {
    var morningHour by remember { mutableIntStateOf(8) }
    var morningMin by remember { mutableIntStateOf(0) }
    var morningMode by remember { mutableStateOf(AlertMode.ALARM) }
    var eveningHour by remember { mutableIntStateOf(22) }
    var eveningMin by remember { mutableIntStateOf(0) }
    var eveningMode by remember { mutableStateOf(AlertMode.ALARM) }
    var pickingMorning by remember { mutableStateOf(false) }
    var pickingEvening by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = {},
        title = {
            Text(
                text = "When do you want your skincare?",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Pick your daily times and whether Gloxy should ring an alarm or send a notification.",
                    fontSize = 13.sp,
                    color = Color(0xFF475569),
                )
                val amText = LocalTime.of(morningHour, morningMin).format(DateTimeFormatter.ofPattern("h:mm a"))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Morning:", fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { pickingMorning = true }) {
                        Text(amText, color = Color(0xFFA84D76), fontWeight = FontWeight.Bold)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeChip(
                        label = "Notification",
                        icon = Icons.Rounded.NotificationsActive,
                        selected = morningMode == AlertMode.NOTIFICATION,
                        onClick = { morningMode = AlertMode.NOTIFICATION },
                        modifier = Modifier.weight(1f),
                    )
                    ModeChip(
                        label = "Alarm",
                        icon = Icons.Rounded.Alarm,
                        selected = morningMode == AlertMode.ALARM,
                        onClick = { morningMode = AlertMode.ALARM },
                        modifier = Modifier.weight(1f),
                    )
                }

                val pmText = LocalTime.of(eveningHour, eveningMin).format(DateTimeFormatter.ofPattern("h:mm a"))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Evening:", fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { pickingEvening = true }) {
                        Text(pmText, color = Color(0xFF5A5E9A), fontWeight = FontWeight.Bold)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeChip(
                        label = "Notification",
                        icon = Icons.Rounded.NotificationsActive,
                        selected = eveningMode == AlertMode.NOTIFICATION,
                        onClick = { eveningMode = AlertMode.NOTIFICATION },
                        modifier = Modifier.weight(1f),
                    )
                    ModeChip(
                        label = "Alarm",
                        icon = Icons.Rounded.Alarm,
                        selected = eveningMode == AlertMode.ALARM,
                        onClick = { eveningMode = AlertMode.ALARM },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onComplete(morningHour, morningMin, morningMode, eveningHour, eveningMin, eveningMode)
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9658F)),
            ) {
                Text("Start My Routine")
            }
        },
    )

    if (pickingMorning) {
        TimePickerModal(
            title = "Morning Skincare Time",
            initialHour = morningHour,
            initialMinute = morningMin,
            onDismiss = { pickingMorning = false },
            onConfirm = { h, m ->
                morningHour = h
                morningMin = m
                pickingMorning = false
            },
        )
    }

    if (pickingEvening) {
        TimePickerModal(
            title = "Evening Skincare Time",
            initialHour = eveningHour,
            initialMinute = eveningMin,
            onDismiss = { pickingEvening = false },
            onConfirm = { h, m ->
                eveningHour = h
                eveningMin = m
                pickingEvening = false
            },
        )
    }
}
