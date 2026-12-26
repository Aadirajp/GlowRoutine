package com.glowroutine.app.ui.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SentimentSatisfiedAlt
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glowroutine.app.data.local.RoutineCatalogue
import com.glowroutine.app.data.model.AlertMode
import com.glowroutine.app.data.model.DailyRecord
import com.glowroutine.app.data.model.DailyTask
import com.glowroutine.app.data.model.DailyTaskPolicy
import com.glowroutine.app.data.model.RoutineSchedule
import com.glowroutine.app.data.model.RoutineSlot
import com.glowroutine.app.data.model.RoutineStepDef
import com.glowroutine.app.data.model.StreakCalculator
import com.glowroutine.app.data.model.StreakStats
import com.glowroutine.app.data.model.TaskKind
import com.glowroutine.app.ui.CelebrationEvent
import com.glowroutine.app.ui.components.ProductThumbnail
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun TodayScreen(
    selectedDate: LocalDate,
    recordsByDate: Map<String, DailyRecord>,
    schedules: Map<RoutineSlot, RoutineSchedule>,
    streakStats: StreakStats = StreakStats(),
    rewardSoundsEnabled: Boolean = true,
    celebrationEvent: CelebrationEvent? = null,
    openPlanTomorrowSignal: Int = 0,
    onClearCelebration: () -> Unit = {},
    onToggleRewardSounds: () -> Unit = {},
    onSelectDate: (LocalDate) -> Unit,
    onToggleStep: (RoutineSlot, String) -> Unit,
    onSelectChoice: (String, String) -> Unit,
    onToggleTask: (LocalDate, String) -> Unit = { _, _ -> },
    onAddTask: (LocalDate, String) -> Unit = { _, _ -> },
    onUpdateTask: (LocalDate, String, String) -> Unit = { _, _, _ -> },
    onDeleteTask: (LocalDate, String) -> Unit = { _, _ -> },
    onOpenSchedule: () -> Unit,
    onOpenShelf: () -> Unit,
    onOpenCamera: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = LocalDate.now()
    val tomorrow = today.plusDays(1)
    val weekStart = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weekDays = (0L..6L).map { weekStart.plusDays(it) }
    val record = recordsByDate[selectedDate.toString()] ?: DailyRecord(selectedDate.toString())
    val tomorrowRecord = recordsByDate[tomorrow.toString()] ?: DailyRecord(tomorrow.toString())
    var showStreakDialog by remember { mutableStateOf(false) }
    var showPlanTomorrowDialog by remember { mutableStateOf(false) }
    var showAddTodayTaskDialog by remember { mutableStateOf(false) }
    var editingTaskTarget by remember { mutableStateOf<Pair<LocalDate, DailyTask>?>(null) }

    LaunchedEffect(openPlanTomorrowSignal) {
        if (openPlanTomorrowSignal > 0) {
            showPlanTomorrowDialog = true
        }
    }

    val morningSchedule = schedules[RoutineSlot.MORNING]
    val middaySchedule = schedules[RoutineSlot.MIDDAY]
    val eveningSchedule = schedules[RoutineSlot.EVENING]

    val targetBedtimeText = remember(morningSchedule?.hour, morningSchedule?.minute) {
        val h = morningSchedule?.hour ?: RoutineSlot.MORNING.defaultHour
        val m = morningSchedule?.minute ?: RoutineSlot.MORNING.defaultMinute
        DailyTaskPolicy.formatTime(DailyTaskPolicy.computeTargetBedtime(h, m))
    }
    val todayDisplayTasks = remember(record.plannedTasks) {
        DailyTaskPolicy.tasksForDisplay(record.plannedTasks)
    }
    val tomorrowCustomTasks = remember(tomorrowRecord.plannedTasks) {
        DailyTaskPolicy.customTasksOnly(tomorrowRecord.plannedTasks)
    }

    LaunchedEffect(celebrationEvent?.id) {
        if (celebrationEvent != null) {
            delay(2700L)
            onClearCelebration()
        }
    }

    val morningSteps = RoutineCatalogue.stepsForSlot(RoutineSlot.MORNING)
    val middaySteps = RoutineCatalogue.stepsForSlot(RoutineSlot.MIDDAY)
    val eveningSteps = RoutineCatalogue.stepsForSlot(RoutineSlot.EVENING)

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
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
                            colors = listOf(
                                Color(0xFFC9658F),
                                Color(0xFFA87AB8),
                                Color(0xFF7C80B8),
                            )
                        )
                    )
                    .statusBarsPadding()
                    .padding(top = 8.dp, bottom = 38.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        val headerTitle = when (selectedDate) {
                            today -> "Today"
                            today.minusDays(1) -> "Yesterday"
                            else -> selectedDate.format(DateTimeFormatter.ofPattern("MMM d"))
                        }
                        Text(
                            text = headerTitle,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.align(Alignment.Center),
                        )
                        Row(
                            modifier = Modifier.align(Alignment.CenterEnd),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onOpenSchedule,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Notifications,
                                    contentDescription = "Reminders & Alarms",
                                    tint = Color.White,
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.28f))
                                    .clickable(onClick = onOpenShelf),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Person,
                                    contentDescription = "My Shelf & Google Drive",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Streak hero strip + quick reward sound toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.22f))
                                .clickable { showStreakDialog = true }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocalFireDepartment,
                                contentDescription = "Streak",
                                tint = if (streakStats.currentStreak > 0) Color(0xFFFDE047) else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (streakStats.currentStreak == 1) {
                                    "1-day streak"
                                } else {
                                    "${streakStats.currentStreak}-day streak"
                                },
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "· Best ${streakStats.bestStreak}",
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.20f))
                                .clickable(onClick = onToggleRewardSounds),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (rewardSoundsEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                                contentDescription = if (rewardSoundsEnabled) "Mute completion chimes" else "Enable completion chimes",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        weekDays.forEach { day ->
                            val dayRecord = recordsByDate[day.toString()]
                            val isSelected = day == selectedDate
                            val hasFullBlock = StreakCalculator.isStreakDay(dayRecord)
                            val hasCompletion = (dayRecord?.completedStepIds?.isNotEmpty() == true)
                            val hasPhoto = (dayRecord?.photoPaths?.isNotEmpty() == true)

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectDate(day) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = day.dayOfWeek.name.take(1),
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Spacer(Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) Color.White else Color.Transparent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = day.dayOfMonth.toString(),
                                        color = if (isSelected) Color(0xFFA84D76) else Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.height(13.dp),
                                ) {
                                    if (hasFullBlock) {
                                        Icon(
                                            imageVector = Icons.Rounded.LocalFireDepartment,
                                            contentDescription = null,
                                            tint = Color(0xFFFDE047),
                                            modifier = Modifier.size(12.dp),
                                        )
                                    } else if (hasCompletion) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(11.dp),
                                        )
                                    }
                                    if (hasPhoto) {
                                        Icon(
                                            imageVector = Icons.Rounded.SentimentSatisfiedAlt,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(11.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Overlapping TOP PRIORITY Daily Tasks card (8hr Sleep + Gym + planned custom tasks)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = (-24).dp)
                    .padding(horizontal = 14.dp),
            ) {
                DailyTasksCard(
                    selectedDate = selectedDate,
                    today = today,
                    tasks = todayDisplayTasks,
                    targetBedtimeText = targetBedtimeText,
                    onToggleTask = { taskId -> onToggleTask(selectedDate, taskId) },
                    onAddClick = { showAddTodayTaskDialog = true },
                    onPlanTomorrowClick = { showPlanTomorrowDialog = true },
                    onEditTask = { task -> editingTaskTarget = selectedDate to task },
                    onDeleteTask = { taskId -> onDeleteTask(selectedDate, taskId) },
                )
            }
        }

        // MORNING skincare card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = (-12).dp)
                    .padding(horizontal = 14.dp),
            ) {
                RoutineCard(
                    slot = RoutineSlot.MORNING,
                    steps = morningSteps,
                    record = record,
                    schedule = morningSchedule,
                    accentBrush = Brush.horizontalGradient(listOf(Color(0xFFF39C72), Color(0xFFD9648C))),
                    titleColor = Color(0xFFB46A55),
                    onToggleStep = { stepId -> onToggleStep(RoutineSlot.MORNING, stepId) },
                    onSelectChoice = onSelectChoice,
                    onClickSchedule = onOpenSchedule,
                )
            }
        }

        // Optional MIDDAY card
        if (middaySchedule?.enabled != false) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(y = (-2).dp)
                        .padding(horizontal = 14.dp),
                ) {
                    RoutineCard(
                        slot = RoutineSlot.MIDDAY,
                        steps = middaySteps,
                        record = record,
                        schedule = middaySchedule,
                        accentBrush = Brush.horizontalGradient(listOf(Color(0xFFF5A962), Color(0xFFE0756E))),
                        titleColor = Color(0xFFC26A45),
                        onToggleStep = { stepId -> onToggleStep(RoutineSlot.MIDDAY, stepId) },
                        onSelectChoice = onSelectChoice,
                        onClickSchedule = onOpenSchedule,
                    )
                }
            }
        }

        // EVENING card (includes nightly Plan Tomorrow strip)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, start = 14.dp, end = 14.dp),
            ) {
                RoutineCard(
                    slot = RoutineSlot.EVENING,
                    steps = eveningSteps,
                    record = record,
                    schedule = eveningSchedule,
                    accentBrush = Brush.horizontalGradient(listOf(Color(0xFF6B93F2), Color(0xFF9E7CF4))),
                    titleColor = Color(0xFF5A5E9A),
                    onToggleStep = { stepId -> onToggleStep(RoutineSlot.EVENING, stepId) },
                    onSelectChoice = onSelectChoice,
                    onClickSchedule = onOpenSchedule,
                    eveningPlanFooter = {
                        PlanTomorrowStrip(
                            targetBedtimeText = targetBedtimeText,
                            extraTaskCount = tomorrowCustomTasks.size,
                            onOpenPlan = { showPlanTomorrowDialog = true },
                        )
                    },
                )
            }
        }

        // Daily Skin Photo Strip Prompt
        item {
            Spacer(Modifier.height(12.dp))
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .clickable(onClick = onOpenCamera),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFFC9658F), Color(0xFF8B74B8))
                                    )
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Daily Skin Progress Photo",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = Color(0xFF1E293B),
                            )
                            val count = record.photoPaths.size
                            Text(
                                text = if (count == 0) {
                                    "Tap to snap today's photo & sync to Drive"
                                } else {
                                    "$count photo(s) saved for ${selectedDate.format(DateTimeFormatter.ofPattern("MMM d"))}"
                                },
                                fontSize = 12.sp,
                                color = Color(0xFF64748B),
                            )
                        }
                    }
                    Text(
                        text = "Open",
                        color = Color(0xFFA84D76),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    )
                }
            }
        }
        }

        // Confetti burst overlay when a routine block or full day completes
        celebrationEvent?.let { event ->
            ConfettiBurstOverlay(
                eventKey = event.id,
                isFullDay = event.isFullDay,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Celebration banner pill
        AnimatedVisibility(
            visible = celebrationEvent != null,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 10.dp, start = 16.dp, end = 16.dp),
        ) {
            celebrationEvent?.let { event ->
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    shadowElevation = 10.dp,
                    modifier = Modifier.clickable(onClick = onClearCelebration),
                    color = Color.Transparent,
                ) {
                    Row(
                        modifier = Modifier
                            .background(
                                Brush.linearGradient(
                                    if (event.isFullDay) {
                                        listOf(Color(0xFFD9468F), Color(0xFF9333EA), Color(0xFF4F46E5))
                                    } else {
                                        listOf(Color(0xFFC9658F), Color(0xFF8B74B8))
                                    }
                                )
                            )
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(Color.White.copy(alpha = 0.24f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (event.isFullDay) Icons.Rounded.EmojiEvents else Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = Color(0xFFFDE047),
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        Column {
                            Text(
                                text = event.title,
                                color = Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = event.subtitle,
                                color = Color.White.copy(alpha = 0.92f),
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showStreakDialog) {
        StreakStatsDialog(
            stats = streakStats,
            onDismiss = { showStreakDialog = false },
        )
    }

    if (showAddTodayTaskDialog) {
        TaskTextDialog(
            title = if (selectedDate == today) "Add Task for Today" else "Add Task for ${selectedDate.format(DateTimeFormatter.ofPattern("MMM d"))}",
            initialText = "",
            confirmLabel = "Add Task",
            onDismiss = { showAddTodayTaskDialog = false },
            onConfirm = { text ->
                onAddTask(selectedDate, text)
                showAddTodayTaskDialog = false
            },
        )
    }

    editingTaskTarget?.let { (date, task) ->
        TaskTextDialog(
            title = "Edit Task",
            initialText = task.title,
            confirmLabel = "Save",
            onDismiss = { editingTaskTarget = null },
            onConfirm = { newTitle ->
                onUpdateTask(date, task.id, newTitle)
                editingTaskTarget = null
            },
        )
    }

    if (showPlanTomorrowDialog) {
        PlanTomorrowDialog(
            tomorrowDate = tomorrow,
            targetBedtimeText = targetBedtimeText,
            customTasks = tomorrowCustomTasks,
            onAddTask = { title -> onAddTask(tomorrow, title) },
            onEditTask = { task -> editingTaskTarget = tomorrow to task },
            onDeleteTask = { taskId -> onDeleteTask(tomorrow, taskId) },
            onDismiss = { showPlanTomorrowDialog = false },
        )
    }
}

@Composable
private fun DailyTasksCard(
    selectedDate: LocalDate,
    today: LocalDate,
    tasks: List<DailyTask>,
    targetBedtimeText: String,
    onToggleTask: (String) -> Unit,
    onAddClick: () -> Unit,
    onPlanTomorrowClick: () -> Unit,
    onEditTask: (DailyTask) -> Unit,
    onDeleteTask: (String) -> Unit,
) {
    val doneCount = tasks.count { it.isCompleted }
    val totalCount = tasks.size
    val allDone = totalCount > 0 && doneCount == totalCount
    val progress = if (totalCount > 0) doneCount.toFloat() / totalCount.toFloat() else 0f
    val accentBrush = Brush.horizontalGradient(listOf(Color(0xFFC9658F), Color(0xFF7C80B8)))
    val titleText = if (selectedDate == today) "TODAY'S TASKS" else "${selectedDate.format(DateTimeFormatter.ofPattern("MMM d")).uppercase()} TASKS"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Column {
            // Subtle top accent strip marking Daily Tasks as #1 priority
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFFF59E0B), Color(0xFFC9658F), Color(0xFF6B70AE))
                        )
                    )
            )
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Checklist,
                            contentDescription = null,
                            tint = Color(0xFF9D4B74),
                            modifier = Modifier.size(19.dp),
                        )
                        Text(
                            text = titleText,
                            color = Color(0xFF9D4B74),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFFFEF3C7),
                        ) {
                            Text(
                                text = "TOP",
                                color = Color(0xFFB45309),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .then(
                                if (allDone || doneCount > 0) {
                                    Modifier.background(accentBrush)
                                } else {
                                    Modifier.background(Color(0xFFECEAF2))
                                }
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = if (allDone) "$doneCount/$totalCount done" else "$doneCount/$totalCount",
                            color = if (allDone || doneCount > 0) Color.White else Color(0xFF5A5E9A),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = Color(0xFFC9658F),
                    trackColor = Color(0xFFF3EFF6),
                )

                Spacer(Modifier.height(10.dp))

                tasks.forEachIndexed { idx, task ->
                    DailyTaskRow(
                        task = task,
                        targetBedtimeText = targetBedtimeText,
                        accentBrush = accentBrush,
                        onToggle = { onToggleTask(task.id) },
                        onEdit = { onEditTask(task) },
                        onDelete = { onDeleteTask(task.id) },
                    )
                    if (idx < tasks.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            thickness = 0.7.dp,
                            color = Color(0xFFF1EFF5),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onAddClick,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9658F)),
                        contentPadding = PaddingValues(vertical = 9.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Add Task", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onPlanTomorrowClick,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 9.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EditCalendar,
                            contentDescription = null,
                            tint = Color(0xFF5A5E9A),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Plan Tomorrow",
                            color = Color(0xFF5A5E9A),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyTaskRow(
    task: DailyTask,
    targetBedtimeText: String,
    accentBrush: Brush,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val (icon, iconBg, iconTint) = when (task.kind) {
        TaskKind.SLEEP_8HR -> Triple(Icons.Rounded.Bedtime, Color(0xFFFDF2F8), Color(0xFFC9658F))
        TaskKind.GYM -> Triple(Icons.Rounded.FitnessCenter, Color(0xFFEEF2FF), Color(0xFF5A5E9A))
        TaskKind.CUSTOM -> Triple(Icons.Rounded.Checklist, Color(0xFFF3F4F6), Color(0xFF475569))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = task.title,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1F2937),
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (task.isPriority) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFFFEF3C7),
                    ) {
                        Text(
                            text = "PRIORITY",
                            color = Color(0xFFB45309),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                } else if (task.isPinned) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFFEEF2FF),
                    ) {
                        Text(
                            text = "DAILY",
                            color = Color(0xFF5A5E9A),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (task.kind == TaskKind.SLEEP_8HR) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Target bedtime: $targetBedtimeText (for 8hr sleep)",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFFA84D76),
                )
            } else if (task.kind == TaskKind.GYM) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Scheduled automatically every day",
                    fontSize = 11.5.sp,
                    color = Color(0xFF64748B),
                )
            }
        }
        if (!task.isPinned) {
            IconButton(
                onClick = onEdit,
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Edit task",
                    tint = Color(0xFF64748B),
                    modifier = Modifier.size(16.dp),
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete task",
                    tint = Color(0xFFDC2626),
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        Spacer(Modifier.width(4.dp))
        GradientCircleCheckbox(
            checked = task.isCompleted,
            accentBrush = accentBrush,
            onClick = onToggle,
        )
    }
}

@Composable
private fun PlanTomorrowStrip(
    targetBedtimeText: String,
    extraTaskCount: Int,
    onOpenPlan: () -> Unit,
) {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 10.dp),
        thickness = 0.7.dp,
        color = Color(0xFFF1EFF5),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFF5F3FF))
            .clickable(onClick = onOpenPlan)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFFEDE9FE)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.EditCalendar,
                contentDescription = null,
                tint = Color(0xFF5A5E9A),
                modifier = Modifier.size(19.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (extraTaskCount == 0) {
                    "Plan Tomorrow's Day"
                } else {
                    "Plan Tomorrow · $extraTaskCount extra task(s)"
                },
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF3730A3),
            )
            Text(
                text = "Target bedtime: $targetBedtimeText (for 8hr sleep) + Gym ready",
                fontSize = 11.sp,
                color = Color(0xFF5A5E9A),
            )
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color(0xFF5A5E9A),
        ) {
            Text(
                text = "Plan",
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun PlanTomorrowDialog(
    tomorrowDate: LocalDate,
    targetBedtimeText: String,
    customTasks: List<DailyTask>,
    onAddTask: (String) -> Unit,
    onEditTask: (DailyTask) -> Unit,
    onDeleteTask: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    val dateLabel = tomorrowDate.format(DateTimeFormatter.ofPattern("EEE, MMM d"))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = "Plan Tomorrow · $dateLabel",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                )
                Text(
                    text = "Target bedtime: $targetBedtimeText (for 8hr sleep)",
                    fontSize = 11.5.sp,
                    color = Color(0xFFA84D76),
                    fontWeight = FontWeight.Medium,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Always included every morning:",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF64748B),
                )
                LockedDailyTaskChip(
                    title = "8 Hours Sleep",
                    badge = "PRIORITY",
                    badgeBg = Color(0xFFFEF3C7),
                    badgeFg = Color(0xFFB45309),
                    icon = Icons.Rounded.Bedtime,
                )
                LockedDailyTaskChip(
                    title = "Gym",
                    badge = "DAILY",
                    badgeBg = Color(0xFFEEF2FF),
                    badgeFg = Color(0xFF5A5E9A),
                    icon = Icons.Rounded.FitnessCenter,
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 2.dp),
                    thickness = 0.7.dp,
                    color = Color(0xFFE2E8F0),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Add a task for tomorrow", fontSize = 13.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            if (draft.isNotBlank()) {
                                onAddTask(draft)
                                draft = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9658F)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text("Add")
                    }
                }

                if (customTasks.isNotEmpty()) {
                    customTasks.forEach { task ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFF8FAFC))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = task.title,
                                fontSize = 13.sp,
                                color = Color(0xFF1E293B),
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onEditTask(task) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit",
                                    tint = Color(0xFF64748B),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            IconButton(
                                onClick = { onDeleteTask(task.id) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete",
                                    tint = Color(0xFFDC2626),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "No extra tasks planned yet — add anything you want reminded about tomorrow morning.",
                        fontSize = 11.5.sp,
                        color = Color(0xFF64748B),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (draft.isNotBlank()) {
                        onAddTask(draft)
                        draft = ""
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5A5E9A)),
            ) {
                Text("Save & Done")
            }
        },
    )
}

@Composable
private fun LockedDailyTaskChip(
    title: String,
    badge: String,
    badgeBg: Color,
    badgeFg: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFF6F2F6))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = badgeFg, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF1E293B),
            modifier = Modifier.weight(1f),
        )
        Surface(shape = RoundedCornerShape(6.dp), color = badgeBg) {
            Text(
                text = badge,
                color = badgeFg,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = "Pinned daily task",
            tint = Color(0xFF94A3B8),
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun TaskTextDialog(
    title: String,
    initialText: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember(initialText) { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Enter task name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { if (text.isNotBlank()) onConfirm(text) },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9658F)),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun StreakStatsDialog(
    stats: StreakStats,
    onDismiss: () -> Unit,
) {
    val progress = (stats.currentStreak.toFloat() / stats.nextMilestone.coerceAtLeast(1).toFloat())
        .coerceIn(0f, 1f)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocalFireDepartment,
                    contentDescription = null,
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier.size(26.dp),
                )
                Text("Your Glow Streak", fontWeight = FontWeight.Bold, fontSize = 19.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StreakStatTile(
                        label = "Current",
                        value = "${stats.currentStreak}d",
                        accent = Color(0xFFC9658F),
                        modifier = Modifier.weight(1f),
                    )
                    StreakStatTile(
                        label = "Best",
                        value = "${stats.bestStreak}d",
                        accent = Color(0xFFF59E0B),
                        modifier = Modifier.weight(1f),
                    )
                    StreakStatTile(
                        label = "Perfect",
                        value = "${stats.perfectDays}",
                        accent = Color(0xFF7C3AED),
                        modifier = Modifier.weight(1f),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFF8F4FA))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Next: ${stats.milestoneLabel}",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp,
                            color = Color(0xFF334155),
                        )
                        Text(
                            text = "${stats.currentStreak}/${stats.nextMilestone}d",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = Color(0xFFC9658F),
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = Color(0xFFC9658F),
                        trackColor = Color(0xFFE9DFF0),
                    )
                }

                Text(
                    text = "Today's completed blocks",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF475569),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RoutineSlot.entries.forEach { slot ->
                        val done = slot in stats.todayCompletedBlocks
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (done) Color(0xFFC9658F) else Color(0xFFF1F5F9),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = (if (done) "✓ " else "") + slot.title.lowercase().replaceFirstChar { it.uppercase() },
                                color = if (done) Color.White else Color(0xFF64748B),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                Text(
                    text = "Total active days: ${stats.totalCompletedDays}. Finish at least one full routine block a day to grow your streak!",
                    fontSize = 11.5.sp,
                    color = Color(0xFF64748B),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC9658F)),
            ) {
                Text("Keep Glowing!")
            }
        },
    )
}

@Composable
private fun StreakStatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.11f))
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = accent,
        )
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF475569),
        )
    }
}

private data class ConfettiParticle(
    val startXFraction: Float,
    val driftX: Float,
    val speedY: Float,
    val rotationSpeed: Float,
    val sizeDp: Float,
    val color: Color,
    val isCircle: Boolean,
)

@Composable
private fun ConfettiBurstOverlay(
    eventKey: Long,
    isFullDay: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = remember {
        listOf(
            Color(0xFFC9658F),
            Color(0xFFFDE047),
            Color(0xFFA87AB8),
            Color(0xFF60A5FA),
            Color(0xFF34D399),
            Color(0xFFFB923C),
            Color(0xFFF472B6),
        )
    }
    val particles = remember(eventKey) {
        val rng = Random(eventKey)
        val count = if (isFullDay) 72 else 46
        List(count) {
            ConfettiParticle(
                startXFraction = rng.nextFloat(),
                driftX = (rng.nextFloat() - 0.5f) * 260f,
                speedY = 0.55f + rng.nextFloat() * 0.75f,
                rotationSpeed = (rng.nextFloat() - 0.5f) * 720f,
                sizeDp = 7f + rng.nextFloat() * 8f,
                color = palette[rng.nextInt(palette.size)],
                isCircle = rng.nextBoolean(),
            )
        }
    }
    val progress = remember(eventKey) { Animatable(0f) }
    LaunchedEffect(eventKey) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 2300, easing = LinearEasing),
        )
    }

    Canvas(modifier = modifier) {
        val p = progress.value
        val alpha = (1f - p * p).coerceIn(0f, 1f)
        particles.forEach { particle ->
            val x = size.width * particle.startXFraction +
                particle.driftX * p +
                sin(p * 10f + particle.startXFraction * 8f) * 18f
            val y = -30f + size.height * particle.speedY * p * 1.15f
            val px = particle.sizeDp * density
            val drawColor = particle.color.copy(alpha = alpha)
            if (particle.isCircle) {
                drawCircle(color = drawColor, radius = px * 0.45f, center = Offset(x, y))
            } else {
                rotate(degrees = p * particle.rotationSpeed, pivot = Offset(x, y)) {
                    drawRect(
                        color = drawColor,
                        topLeft = Offset(x - px * 0.5f, y - px * 0.25f),
                        size = Size(px, px * 0.5f),
                    )
                }
            }
        }
    }
}

@Composable
private fun RoutineCard(
    slot: RoutineSlot,
    steps: List<RoutineStepDef>,
    record: DailyRecord,
    schedule: RoutineSchedule?,
    accentBrush: Brush,
    titleColor: Color,
    onToggleStep: (String) -> Unit,
    onSelectChoice: (String, String) -> Unit,
    onClickSchedule: () -> Unit,
    eveningPlanFooter: (@Composable () -> Unit)? = null,
) {
    val doneCount = steps.count { record.completedStepIds.contains(it.id) }
    val totalCount = steps.size
    val allDone = totalCount > 0 && doneCount == totalCount

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (slot == RoutineSlot.EVENING) Icons.Rounded.DarkMode else Icons.Rounded.WbSunny,
                        contentDescription = null,
                        tint = titleColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = slot.title,
                        color = titleColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    )
                    if (schedule != null && schedule.enabled) {
                        Spacer(Modifier.width(8.dp))
                        val timeFormatted = LocalTime.of(schedule.hour, schedule.minute)
                            .format(DateTimeFormatter.ofPattern("h:mm a"))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFF3F4F6))
                                .clickable(onClick = onClickSchedule)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            if (schedule.alertMode == AlertMode.ALARM) {
                                Icon(
                                    imageVector = Icons.Rounded.Alarm,
                                    contentDescription = null,
                                    tint = Color(0xFF64748B),
                                    modifier = Modifier.size(11.dp),
                                )
                                Spacer(Modifier.width(3.dp))
                            }
                            Text(
                                text = timeFormatted,
                                fontSize = 10.5.sp,
                                color = Color(0xFF475569),
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .then(
                            if (allDone || doneCount > 0) {
                                Modifier.background(accentBrush)
                            } else {
                                Modifier.background(Color(0xFFECEAF2))
                            }
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (allDone) "$doneCount/$totalCount done" else "$doneCount/$totalCount",
                        color = if (allDone || doneCount > 0) Color.White else Color(0xFF5A5E9A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            steps.forEachIndexed { idx, step ->
                val isChecked = record.completedStepIds.contains(step.id)
                if (step.choices.isEmpty()) {
                    StepRow(
                        step = step,
                        isChecked = isChecked,
                        accentBrush = accentBrush,
                        onToggle = { onToggleStep(step.id) },
                    )
                } else {
                    ChoiceStepBlock(
                        step = step,
                        selectedChoiceId = record.selectedChoices[step.id] ?: step.defaultChoiceId,
                        isChecked = isChecked,
                        accentBrush = accentBrush,
                        onPickChoice = { choiceId ->
                            onSelectChoice(step.id, choiceId)
                            if (!isChecked) {
                                onToggleStep(step.id)
                            }
                        },
                        onToggleCurrent = { onToggleStep(step.id) },
                    )
                }
                if (idx < steps.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        thickness = 0.7.dp,
                        color = Color(0xFFF1EFF5),
                    )
                }
            }
            eveningPlanFooter?.invoke()
        }
    }
}

@Composable
private fun StepRow(
    step: RoutineStepDef,
    isChecked: Boolean,
    accentBrush: Brush,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProductThumbnail(artType = step.artType, size = 42.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = step.stepTitle,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1F2937),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color(0xFF374151), fontWeight = FontWeight.Medium)) {
                        append(step.productName)
                    }
                    append("  ")
                    withStyle(SpanStyle(color = Color(0xFF9CA3AF))) {
                        append(step.brandName)
                    }
                },
                fontSize = 13.sp,
            )
        }
        Spacer(Modifier.width(10.dp))
        GradientCircleCheckbox(
            checked = isChecked,
            accentBrush = accentBrush,
            onClick = onToggle,
        )
    }
}

@Composable
private fun ChoiceStepBlock(
    step: RoutineStepDef,
    selectedChoiceId: String?,
    isChecked: Boolean,
    accentBrush: Brush,
    onPickChoice: (String) -> Unit,
    onToggleCurrent: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = step.stepTitle,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1F2937),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFFF3EFF6))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "choice",
                    color = Color(0xFF6B7280),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .padding(start = 6.dp, top = 4.dp, bottom = 4.dp)
                    .width(2.dp)
                    .height((step.choices.size * 52).dp)
                    .background(Color(0xFFE5E0EC)),
            )
            Spacer(Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                step.choices.forEach { choice ->
                    val isThisSelected = choice.id == selectedChoiceId
                    val showChecked = isChecked && isThisSelected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isThisSelected) onToggleCurrent() else onPickChoice(choice.id)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ProductThumbnail(artType = choice.artType, size = 38.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = choice.productName,
                                fontSize = 14.sp,
                                fontWeight = if (isThisSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = Color(0xFF1F2937),
                            )
                            Text(
                                text = choice.brandName,
                                fontSize = 12.sp,
                                color = Color(0xFF9CA3AF),
                            )
                        }
                        GradientCircleCheckbox(
                            checked = showChecked,
                            accentBrush = accentBrush,
                            onClick = {
                                if (isThisSelected) onToggleCurrent() else onPickChoice(choice.id)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GradientCircleCheckbox(
    checked: Boolean,
    accentBrush: Brush,
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val borderColor by animateColorAsState(
        targetValue = if (checked) Color.Transparent else Color(0xFFD1D5DB),
        label = "checkboxBorder",
    )
    val scale = remember { Animatable(1f) }
    var previousChecked by remember { mutableStateOf(checked) }
    LaunchedEffect(checked) {
        if (checked && !previousChecked) {
            scale.snapTo(0.82f)
            scale.animateTo(
                targetValue = 1.24f,
                animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
            )
            scale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            )
        }
        previousChecked = checked
    }
    Box(
        modifier = Modifier
            .size(30.dp)
            .scale(scale.value)
            .clip(CircleShape)
            .then(
                if (checked) {
                    Modifier.background(accentBrush)
                } else {
                    Modifier
                        .background(Color.White)
                        .border(1.5.dp, borderColor, CircleShape)
                }
            )
            .clickable {
                haptics.performHapticFeedback(
                    if (!checked) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
                )
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Done",
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
