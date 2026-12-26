package com.glowroutine.app.ui.alarm

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowroutine.app.data.model.RoutineSlot
import com.glowroutine.app.notifications.AlarmService
import com.glowroutine.app.notifications.ReminderReceiver
import com.glowroutine.app.ui.theme.GlowRoutineTheme
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class AlarmRingingActivity : ComponentActivity() {

    private var slot by mutableStateOf(RoutineSlot.MORNING)
    private var remainingSteps by mutableStateOf(-1)
    private var isTest by mutableStateOf(false)
    private var taskSummary by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureLockScreenWindow()
        readExtrasAndEnsureService(intent)

        setContent {
            GlowRoutineTheme {
                val activeState by AlarmService.ringingState.collectAsState()
                var sawActiveState by remember { mutableStateOf(activeState != null) }

                LaunchedEffect(activeState) {
                    if (activeState != null) {
                        sawActiveState = true
                    } else if (sawActiveState) {
                        // Alarm was stopped from the notification action or overlay.
                        finish()
                    }
                }

                val displaySlot = activeState?.slot ?: slot
                val displayTime = activeState?.timeText
                    ?: LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a"))
                val displayRemaining = activeState?.remainingSteps ?: remainingSteps
                val displayTest = activeState?.isTest ?: isTest
                val displayTaskSummary = activeState?.taskSummary?.ifBlank { taskSummary } ?: taskSummary

                AlarmScreen(
                    slot = displaySlot,
                    timeText = displayTime,
                    remainingSteps = displayRemaining,
                    isTest = displayTest,
                    taskSummary = displayTaskSummary,
                    onTurnOff = { stopAlarmAndFinish(openRoutine = false) },
                    onOpenRoutine = { stopAlarmAndFinish(openRoutine = true) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readExtrasAndEnsureService(intent)
    }

    private fun configureLockScreenWindow() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }

    private fun readExtrasAndEnsureService(intent: Intent) {
        val slotName = intent.getStringExtra(ReminderReceiver.EXTRA_SLOT)
        slot = slotName?.let { runCatching { RoutineSlot.valueOf(it) }.getOrNull() } ?: RoutineSlot.MORNING
        remainingSteps = intent.getIntExtra(AlarmService.EXTRA_REMAINING_STEPS, -1)
        isTest = intent.getBooleanExtra(ReminderReceiver.EXTRA_IS_TEST, false)
        taskSummary = intent.getStringExtra(AlarmService.EXTRA_TASK_SUMMARY).orEmpty()

        if (AlarmService.ringingState.value == null) {
            AlarmService.start(
                context = this,
                slot = slot,
                remainingSteps = remainingSteps,
                isTest = isTest,
                skipUi = true,
            )
        }
    }

    private fun stopAlarmAndFinish(openRoutine: Boolean) {
        AlarmService.stop(this, openRoutine = openRoutine)
        finish()
    }
}

@Composable
private fun AlarmScreen(
    slot: RoutineSlot,
    timeText: String,
    remainingSteps: Int,
    isTest: Boolean,
    taskSummary: String,
    onTurnOff: () -> Unit,
    onOpenRoutine: () -> Unit,
) {
    val label = AlarmService.slotDisplayName(slot)
    val stepsPrefix = when {
        remainingSteps == 1 -> "1 step waiting. "
        remainingSteps > 1 -> "$remainingSteps steps waiting. "
        else -> ""
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFC9658F),
                        Color(0xFF9F77B3),
                        Color(0xFF6B70AE),
                    )
                )
            )
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .background(Color.White.copy(alpha = 0.22f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Alarm,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(48.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
            Text(
                text = timeText,
                color = Color.White,
                fontSize = 44.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isTest) "$label Time (Test)" else "$label Time",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "${stepsPrefix}Until you check off every step, reminders will repeat every 15 minutes (max 4 times).",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
            if (taskSummary.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = taskSummary,
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(34.dp))
            Button(
                onClick = onOpenRoutine,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(28.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF9D4B74),
                ),
            ) {
                Text(
                    text = if (slot == RoutineSlot.EVENING) "Turn Off & Plan Tomorrow" else "Turn Off & Start Routine",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(14.dp))
            OutlinedButton(
                onClick = onTurnOff,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(28.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.8f)),
            ) {
                Text("Turn Off Alarm", fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
