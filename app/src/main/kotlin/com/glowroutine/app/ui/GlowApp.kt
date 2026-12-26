package com.glowroutine.app.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.glowroutine.app.ui.camera.CameraScreen
import com.glowroutine.app.ui.progress.ProgressScreen
import com.glowroutine.app.ui.schedule.OnboardingScheduleDialog
import com.glowroutine.app.ui.schedule.ScheduleScreen
import com.glowroutine.app.ui.shelf.ShelfScreen
import com.glowroutine.app.ui.today.TodayScreen

enum class GlowTab {
    TODAY,
    PROGRESS,
    SCHEDULE,
    SHELF,
}

@Composable
fun GlowApp(
    openPlanTomorrowSignal: Int = 0,
    vm: GlowViewModel = viewModel(),
) {
    var activeTab by remember { mutableStateOf(GlowTab.TODAY) }
    var showCamera by remember { mutableStateOf(false) }

    val selectedDate by vm.selectedDate.collectAsState()
    val recordsByDate by vm.recordsByDate.collectAsState()
    val schedules by vm.schedules.collectAsState()
    val photos by vm.photos.collectAsState()
    val unmirrorFrontCamera by vm.unmirrorFrontCamera.collectAsState()
    val rewardSoundsEnabled by vm.rewardSoundsEnabled.collectAsState()
    val bedtimeReminderEnabled by vm.bedtimeReminderEnabled.collectAsState()
    val streakStats by vm.streakStats.collectAsState()
    val celebrationEvent by vm.celebrationEvent.collectAsState()
    val driveState by vm.driveSyncState.collectAsState()
    val updateState by vm.updateState.collectAsState()
    val consentIntent by vm.consentIntent.collectAsState()
    val onboardingDone by vm.onboardingCompleted.collectAsState()

    androidx.compose.runtime.LaunchedEffect(openPlanTomorrowSignal) {
        if (openPlanTomorrowSignal > 0) {
            showCamera = false
            activeTab = GlowTab.TODAY
        }
    }

    if (showCamera) {
        CameraScreen(
            selectedDate = selectedDate,
            unmirrorFrontCapture = unmirrorFrontCamera,
            onToggleUnmirror = vm::setUnmirrorFrontCamera,
            onPhotoCaptured = { path ->
                vm.onPhotoCaptured(path)
                showCamera = false
                activeTab = GlowTab.PROGRESS
            },
            onClose = { showCamera = false },
        )
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when (activeTab) {
            GlowTab.TODAY -> TodayScreen(
                selectedDate = selectedDate,
                recordsByDate = recordsByDate,
                schedules = schedules,
                streakStats = streakStats,
                rewardSoundsEnabled = rewardSoundsEnabled,
                celebrationEvent = celebrationEvent,
                openPlanTomorrowSignal = openPlanTomorrowSignal,
                onClearCelebration = vm::clearCelebration,
                onToggleRewardSounds = { vm.setRewardSoundsEnabled(!rewardSoundsEnabled) },
                onSelectDate = vm::selectDate,
                onToggleStep = vm::toggleStep,
                onSelectChoice = vm::selectChoice,
                onToggleTask = vm::toggleTask,
                onAddTask = vm::addTask,
                onUpdateTask = vm::updateTask,
                onDeleteTask = vm::deleteTask,
                onOpenSchedule = { activeTab = GlowTab.SCHEDULE },
                onOpenShelf = { activeTab = GlowTab.SHELF },
                onOpenCamera = { showCamera = true },
            )

            GlowTab.PROGRESS -> ProgressScreen(
                photos = photos,
                onOpenCamera = { showCamera = true },
                onSharePhoto = vm::buildSharePhotoIntent,
                onFlipPhoto = vm::flipExistingPhoto,
                onDeletePhoto = vm::deletePhoto,
            )

            GlowTab.SCHEDULE -> ScheduleScreen(
                schedules = schedules,
                bedtimeReminderEnabled = bedtimeReminderEnabled,
                onToggleBedtimeReminder = vm::setBedtimeReminderEnabled,
                onSaveSchedule = vm::saveSchedule,
                onImportCustomAlarm = vm::importCustomAlarm,
                onTestAlarmOrNotification = vm::testAlarmOrNotificationNow,
                onTestFollowUp = vm::testFollowUpMessageNow,
            )

            GlowTab.SHELF -> ShelfScreen(
                driveClient = vm.driveClient,
                driveState = driveState,
                updateState = updateState,
                appUpdater = vm.appUpdater,
                consentIntent = consentIntent,
                onGoogleSignInResult = vm::onGoogleSignInResult,
                onSyncNow = vm::syncDriveNow,
                onDisconnect = vm::disconnectGoogleDrive,
                onClearConsentIntent = vm::clearConsentIntent,
                onShareBackup = vm::buildShareBackupIntent,
                onSaveUpdateRepo = vm::saveUpdateRepoAndCheck,
                onCheckForUpdates = { vm.checkForUpdates(silent = false) },
                onDownloadUpdate = vm::downloadUpdate,
            )
        }

        // Non-intrusive 1-tap update banner when a newer GitHub Release is detected
        val availableRelease = updateState.availableRelease
        if (availableRelease != null && !updateState.bannerDismissed && activeTab != GlowTab.SHELF) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 48.dp, start = 16.dp, end = 16.dp)
                    .fillMaxWidth()
                    .clickable { activeTab = GlowTab.SHELF },
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF0F766E),
                shadowElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Update ${availableRelease.versionTag} available",
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Tap to open 1-tap installer in My Shelf",
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 11.5.sp,
                        )
                    }
                    Text(
                        text = "Dismiss",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { vm.dismissUpdateBanner() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }

        // Bottom Navigation Bar with central gradient "+" Camera button
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(10.dp, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)),
                color = Color.White,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BottomNavItem(
                        label = "Today",
                        selected = activeTab == GlowTab.TODAY,
                        selectedIcon = Icons.Rounded.Home,
                        unselectedIcon = Icons.Outlined.Home,
                        onClick = { activeTab = GlowTab.TODAY },
                    )
                    BottomNavItem(
                        label = "Progress",
                        selected = activeTab == GlowTab.PROGRESS,
                        selectedIcon = Icons.Rounded.PhotoLibrary,
                        unselectedIcon = Icons.Outlined.PhotoLibrary,
                        onClick = { activeTab = GlowTab.PROGRESS },
                    )
                    Spacer(Modifier.size(56.dp))
                    BottomNavItem(
                        label = "Schedule",
                        selected = activeTab == GlowTab.SCHEDULE,
                        selectedIcon = Icons.Rounded.Notifications,
                        unselectedIcon = Icons.Outlined.Notifications,
                        onClick = { activeTab = GlowTab.SCHEDULE },
                    )
                    BottomNavItem(
                        label = "My Shelf",
                        selected = activeTab == GlowTab.SHELF,
                        selectedIcon = Icons.Rounded.Inventory2,
                        unselectedIcon = Icons.Outlined.Inventory2,
                        onClick = { activeTab = GlowTab.SHELF },
                    )
                }
            }

            // Center "+" Camera button matching mockup
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-18).dp)
                    .size(58.dp)
                    .shadow(8.dp, CircleShape)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFFC9658F), Color(0xFF8D78B8))
                        )
                    )
                    .clickable { showCamera = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Take Daily Photo",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }

    if (onboardingDone == false) {
        OnboardingScheduleDialog(
            onComplete = vm::completeOnboarding,
        )
    }
}

@Composable
private fun BottomNavItem(
    label: String,
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    onClick: () -> Unit,
) {
    val activeColor = Color(0xFFC9658F)
    val inactiveColor = Color(0xFF94A3B8)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = if (selected) selectedIcon else unselectedIcon,
            contentDescription = label,
            tint = if (selected) activeColor else inactiveColor,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) activeColor else inactiveColor,
        )
    }
}
