package com.glowroutine.app.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.glowroutine.app.data.drive.DriveApiClient
import com.glowroutine.app.data.drive.DriveResult
import com.glowroutine.app.data.drive.DriveSyncWorker
import com.glowroutine.app.data.local.GlowDatabaseHelper
import com.glowroutine.app.data.local.PreferencesManager
import com.glowroutine.app.data.local.RoutineCatalogue
import com.glowroutine.app.data.model.AlertMode
import com.glowroutine.app.data.model.DailyRecord
import com.glowroutine.app.data.model.DailyTaskPolicy
import com.glowroutine.app.data.model.DriveSyncHistoryPayload
import com.glowroutine.app.data.model.DriveSyncUiState
import com.glowroutine.app.data.model.PhotoQueueItem
import com.glowroutine.app.data.model.RoutineSchedule
import com.glowroutine.app.data.model.RoutineSlot
import com.glowroutine.app.data.model.StreakCalculator
import com.glowroutine.app.data.model.StreakStats
import com.glowroutine.app.notifications.NotificationChannels
import com.glowroutine.app.notifications.ReminderReceiver
import com.glowroutine.app.notifications.ReminderScheduler
import com.glowroutine.app.notifications.RewardCue
import com.glowroutine.app.notifications.RewardSoundPlayer
import com.glowroutine.app.notifications.SoundCatalogue
import com.glowroutine.app.update.AppUpdatePolicy
import com.glowroutine.app.update.AppUpdateUiState
import com.glowroutine.app.update.AppUpdater
import com.glowroutine.app.update.UpdateCheckResult
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

data class CelebrationEvent(
    val id: Long,
    val title: String,
    val subtitle: String,
    val isFullDay: Boolean,
)

class GlowViewModel(application: Application) : AndroidViewModel(application) {

    private val db = GlowDatabaseHelper(application)
    private val prefs = PreferencesManager(application)
    private val scheduler = ReminderScheduler(application)
    private val rewardSounds = RewardSoundPlayer(application)
    val appUpdater = AppUpdater(application)
    val driveClient = DriveApiClient(application)

    private val _selectedDate = MutableStateFlow(LocalDate.now())
    private val _isSyncing = MutableStateFlow(false)
    private val _syncStatus = MutableStateFlow("Not connected — logs & photos stored locally")
    private val _consentIntent = MutableStateFlow<Intent?>(null)
    private val _celebrationEvent = MutableStateFlow<CelebrationEvent?>(null)
    private val _updateState = MutableStateFlow(
        appUpdater.getCurrentVersion().let { (name, code) ->
            AppUpdateUiState(
                currentVersionName = name,
                currentVersionCode = code,
            )
        }
    )

    val selectedDate: StateFlow<LocalDate> = _selectedDate
    val consentIntent: StateFlow<Intent?> = _consentIntent
    val celebrationEvent: StateFlow<CelebrationEvent?> = _celebrationEvent
    val updateState: StateFlow<AppUpdateUiState> = _updateState

    val onboardingCompleted: StateFlow<Boolean?> = prefs.onboardingCompletedFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val unmirrorFrontCamera: StateFlow<Boolean> = prefs.unmirrorFrontCameraFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val rewardSoundsEnabled: StateFlow<Boolean> = prefs.rewardSoundsEnabledFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val bedtimeReminderEnabled: StateFlow<Boolean> = prefs.bedtimeReminderEnabledFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val schedules: StateFlow<Map<RoutineSlot, RoutineSchedule>> = prefs.schedulesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val recordsByDate: StateFlow<Map<String, DailyRecord>> = db.recordsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val streakStats: StateFlow<StreakStats> = combine(
        db.recordsFlow,
        prefs.schedulesFlow,
    ) { records, schedMap ->
        val enabled = schedMap.values.filter { it.enabled }.map { it.slot }.toSet()
            .ifEmpty { RoutineSlot.entries.toSet() }
        StreakCalculator.calculate(records, enabledSlots = enabled)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StreakStats())

    val photos: StateFlow<List<PhotoQueueItem>> = db.photosFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val driveSyncState: StateFlow<DriveSyncUiState> = combine(
        prefs.driveAccountEmailFlow,
        prefs.lastDriveSyncMsFlow,
        db.photosFlow,
        _isSyncing,
        _syncStatus,
    ) { email, lastSync, photoList, syncing, status ->
        val pending = photoList.count { !it.uploaded }
        DriveSyncUiState(
            accountEmail = email,
            isSyncing = syncing,
            lastSyncEpochMs = lastSync,
            pendingUploads = pending,
            statusMessage = when {
                syncing -> "Syncing daily logs & photos to Google Drive..."
                email != null && pending == 0 -> "Connected to $email — all synced"
                email != null -> "Connected to $email — $pending photo(s) queued"
                else -> status
            },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, DriveSyncUiState())

    init {
        NotificationChannels.ensureCreated(application)
        db.ensureTodayExists()
        viewModelScope.launch {
            val currentSchedules = prefs.getSchedules()
            val bedtimeEnabled = prefs.getBedtimeReminderEnabled()
            scheduler.scheduleAll(currentSchedules, bedtimeReminderEnabled = bedtimeEnabled)
            driveClient.getSignedInAccount()?.email?.let { email ->
                prefs.setDriveAccountEmail(email)
            }
            val savedRepo = prefs.getUpdateRepo()
            _updateState.value = _updateState.value.copy(
                githubRepo = savedRepo,
                statusMessage = if (savedRepo.isBlank()) {
                    "Add your GitHub repo (owner/repo) to enable 1-tap updates."
                } else {
                    "Connected to $savedRepo"
                },
            )
            if (savedRepo.isNotBlank()) {
                checkForUpdates(silent = true)
            }
        }
    }

    fun selectDate(date: LocalDate) {
        _selectedDate.value = date
        db.getOrCreateRecord(date.toString())
    }

    fun toggleStep(slot: RoutineSlot, stepId: String) {
        val dateStr = _selectedDate.value.toString()
        val previous = db.getRecord(dateStr)
        val beforeCompleted = previous?.completedStepIds ?: emptySet()
        val beforeBlocks = StreakCalculator.completedSlots(previous)

        val updated = db.toggleStep(dateStr, stepId)
        val checkedOn = stepId in updated.completedStepIds && stepId !in beforeCompleted

        if (checkedOn) {
            val afterBlocks = StreakCalculator.completedSlots(updated)
            val enabledSlots = schedules.value.values.filter { it.enabled }.map { it.slot }.toSet()
                .ifEmpty { RoutineSlot.entries.toSet() }
            val completedThisBlock = slot in afterBlocks && slot !in beforeBlocks
            val completedWholeDay = completedThisBlock && StreakCalculator.isPerfectDay(updated, enabledSlots)
            val soundOn = rewardSoundsEnabled.value

            when {
                completedWholeDay -> {
                    if (soundOn) rewardSounds.play(RewardCue.ALL_DAY_COMPLETE)
                    val newStreak = StreakCalculator.calculate(
                        recordsByDate = recordsByDate.value + (dateStr to updated),
                        enabledSlots = enabledSlots,
                    ).currentStreak
                    _celebrationEvent.value = CelebrationEvent(
                        id = System.currentTimeMillis(),
                        title = "Full Day Glow Complete!",
                        subtitle = if (newStreak > 0) "Day $newStreak streak locked in — amazing!" else "Every single step done today!",
                        isFullDay = true,
                    )
                }

                completedThisBlock -> {
                    if (soundOn) rewardSounds.play(RewardCue.BLOCK_COMPLETE)
                    val label = when (slot) {
                        RoutineSlot.MORNING -> "Morning Glow Complete!"
                        RoutineSlot.MIDDAY -> "Midday SPF Refreshed!"
                        RoutineSlot.EVENING -> "Evening Barrier Sealed!"
                    }
                    val newStreak = StreakCalculator.calculate(
                        recordsByDate = recordsByDate.value + (dateStr to updated),
                        enabledSlots = enabledSlots,
                    ).currentStreak
                    _celebrationEvent.value = CelebrationEvent(
                        id = System.currentTimeMillis(),
                        title = label,
                        subtitle = if (newStreak > 0) "Keep it up! $newStreak-day streak going strong!" else "That block is 100% done!",
                        isFullDay = false,
                    )
                }

                else -> {
                    if (soundOn) rewardSounds.play(RewardCue.STEP_TICK)
                }
            }
        }

        if (dateStr == LocalDate.now().toString()) {
            scheduler.syncSlotCompletionState(
                slot = slot,
                date = dateStr,
                completedStepIds = updated.completedStepIds,
            )
        }
        DriveSyncWorker.enqueueSync(getApplication())
    }

    fun clearCelebration() {
        _celebrationEvent.value = null
    }

    fun setRewardSoundsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setRewardSoundsEnabled(enabled)
        }
    }

    fun setBedtimeReminderEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setBedtimeReminderEnabled(enabled)
            val morning = prefs.getSchedules()[RoutineSlot.MORNING]
            if (morning != null) {
                scheduler.scheduleBedtimeReminder(morning, enabled)
            } else {
                scheduler.cancelBedtimeReminder()
            }
        }
    }

    fun toggleTask(date: LocalDate, taskId: String) {
        val dateStr = date.toString()
        val before = db.getRecord(dateStr)?.plannedTasks ?: emptyList()
        val beforeCompleted = DailyTaskPolicy.tasksForDisplay(before)
            .firstOrNull { it.id == taskId }?.isCompleted ?: false
        val wasAllDone = DailyTaskPolicy.areAllTasksCompleted(before)

        val updated = db.toggleTask(dateStr, taskId)
        val afterList = DailyTaskPolicy.tasksForDisplay(updated.plannedTasks)
        val nowCompleted = afterList.firstOrNull { it.id == taskId }?.isCompleted ?: false
        val nowAllDone = DailyTaskPolicy.areAllTasksCompleted(afterList)

        if (nowCompleted && !beforeCompleted) {
            val soundOn = rewardSoundsEnabled.value
            if (nowAllDone && !wasAllDone) {
                if (soundOn) rewardSounds.play(RewardCue.BLOCK_COMPLETE)
                _celebrationEvent.value = CelebrationEvent(
                    id = System.currentTimeMillis(),
                    title = "All Daily Tasks Complete!",
                    subtitle = "8hr sleep, Gym & every planned task crushed today!",
                    isFullDay = false,
                )
            } else if (soundOn) {
                rewardSounds.play(RewardCue.STEP_TICK)
            }
        }
        DriveSyncWorker.enqueueSync(getApplication())
    }

    fun addTask(date: LocalDate, title: String) {
        db.addCustomTask(date.toString(), title)
        DriveSyncWorker.enqueueSync(getApplication())
    }

    fun updateTask(date: LocalDate, taskId: String, title: String) {
        db.updateCustomTask(date.toString(), taskId, title)
        DriveSyncWorker.enqueueSync(getApplication())
    }

    fun deleteTask(date: LocalDate, taskId: String) {
        db.deleteCustomTask(date.toString(), taskId)
        DriveSyncWorker.enqueueSync(getApplication())
    }

    fun saveUpdateRepoAndCheck(rawRepo: String) {
        val normalized = AppUpdatePolicy.normalizeRepo(rawRepo)
        if (normalized == null) {
            _updateState.value = _updateState.value.copy(
                statusMessage = "Use format owner/repo (e.g. username/GlowRoutine).",
            )
            return
        }
        viewModelScope.launch {
            prefs.setUpdateRepo(normalized)
            _updateState.value = _updateState.value.copy(
                githubRepo = normalized,
                bannerDismissed = false,
                availableRelease = null,
                downloadedApkPath = null,
            )
            checkForUpdates(silent = false)
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        val current = _updateState.value
        if (current.isChecking || current.isDownloading) return
        val repo = current.githubRepo.trim()
        if (repo.isEmpty()) {
            if (!silent) {
                _updateState.value = current.copy(
                    statusMessage = "Add your GitHub repo (owner/repo) first.",
                )
            }
            return
        }
        viewModelScope.launch {
            _updateState.value = _updateState.value.copy(
                isChecking = true,
                statusMessage = if (silent) _updateState.value.statusMessage else "Checking GitHub Releases...",
            )
            when (val res = appUpdater.checkLatestRelease(repo, current.currentVersionName)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _updateState.value = _updateState.value.copy(
                        isChecking = false,
                        availableRelease = res.release,
                        bannerDismissed = false,
                        downloadedApkPath = null,
                        statusMessage = "Update ${res.release.versionTag} available! Tap to download & install.",
                    )
                }

                is UpdateCheckResult.UpToDate -> {
                    _updateState.value = _updateState.value.copy(
                        isChecking = false,
                        availableRelease = null,
                        downloadedApkPath = null,
                        statusMessage = "You're up to date (latest: ${res.latestTag}).",
                    )
                }

                is UpdateCheckResult.Error -> {
                    _updateState.value = _updateState.value.copy(
                        isChecking = false,
                        statusMessage = if (silent) _updateState.value.statusMessage else res.message,
                    )
                }
            }
        }
    }

    fun downloadUpdate(onReadyToInstall: (String) -> Unit) {
        val state = _updateState.value
        val existingPath = state.downloadedApkPath
        if (existingPath != null && File(existingPath).exists()) {
            onReadyToInstall(existingPath)
            return
        }
        val release = state.availableRelease ?: return
        if (state.isDownloading) return

        viewModelScope.launch {
            _updateState.value = _updateState.value.copy(
                isDownloading = true,
                downloadProgress = 0f,
                statusMessage = "Downloading ${release.apkName}...",
            )
            val result = appUpdater.downloadApk(release) { progress ->
                _updateState.value = _updateState.value.copy(
                    downloadProgress = progress,
                    statusMessage = "Downloading ${release.versionTag}... ${(progress * 100).toInt()}%",
                )
            }
            result.onSuccess { path ->
                _updateState.value = _updateState.value.copy(
                    isDownloading = false,
                    downloadProgress = 1f,
                    downloadedApkPath = path,
                    statusMessage = "Ready to install ${release.versionTag}!",
                )
                onReadyToInstall(path)
            }.onFailure { err ->
                _updateState.value = _updateState.value.copy(
                    isDownloading = false,
                    downloadProgress = 0f,
                    statusMessage = err.message ?: "Download failed. Please try again.",
                )
            }
        }
    }

    fun dismissUpdateBanner() {
        _updateState.value = _updateState.value.copy(bannerDismissed = true)
    }

    override fun onCleared() {
        rewardSounds.release()
        super.onCleared()
    }

    fun selectChoice(stepId: String, choiceId: String) {
        val dateStr = _selectedDate.value.toString()
        db.selectChoice(dateStr, stepId, choiceId)
        DriveSyncWorker.enqueueSync(getApplication())
    }

    fun saveSchedule(schedule: RoutineSchedule) {
        viewModelScope.launch {
            prefs.saveSchedule(schedule)
            if (schedule.enabled) {
                scheduler.schedulePrimary(schedule)
            } else {
                scheduler.cancelPrimary(schedule.slot)
                scheduler.cancelFollowUps(schedule.slot, LocalDate.now().toString())
            }
            if (schedule.slot == RoutineSlot.MORNING) {
                scheduler.scheduleBedtimeReminder(schedule, prefs.getBedtimeReminderEnabled())
            }
        }
    }

    fun importCustomAlarm(
        schedule: RoutineSchedule,
        uri: android.net.Uri,
        onResult: (Boolean) -> Unit = {},
    ) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val copied = SoundCatalogue.copyCustomAlarmToInternal(
                context = getApplication(),
                slot = schedule.slot,
                sourceUri = uri,
            )
            if (copied != null) {
                val (localPath, displayName) = copied
                val updated = schedule.copy(
                    alarmSoundId = RoutineSchedule.CUSTOM_ALARM_SOUND_ID,
                    customAlarmUri = localPath,
                    customAlarmName = displayName,
                )
                prefs.saveSchedule(updated)
                if (updated.enabled) {
                    scheduler.schedulePrimary(updated)
                }
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onResult(true)
                }
            } else {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    onResult(false)
                }
            }
        }
    }

    fun completeOnboarding(morningHour: Int, morningMin: Int, morningMode: AlertMode, eveningHour: Int, eveningMin: Int, eveningMode: AlertMode) {
        viewModelScope.launch {
            val list = listOf(
                RoutineSchedule(RoutineSlot.MORNING, morningHour, morningMin, enabled = true, alertMode = morningMode),
                RoutineSchedule(RoutineSlot.MIDDAY, 13, 30, enabled = true, alertMode = AlertMode.NOTIFICATION),
                RoutineSchedule(RoutineSlot.EVENING, eveningHour, eveningMin, enabled = true, alertMode = eveningMode),
            )
            prefs.completeOnboarding(list)
            scheduler.scheduleAll(list.associateBy { it.slot }, bedtimeReminderEnabled = prefs.getBedtimeReminderEnabled())
        }
    }

    fun setUnmirrorFrontCamera(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setUnmirrorFrontCamera(enabled)
        }
    }

    fun flipExistingPhoto(localPath: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.glowroutine.app.ui.camera.PhotoOrientationHelper.normalizeAndOptionalFlip(
                photoPath = localPath,
                flipHorizontally = true,
            )
            DriveSyncWorker.enqueueSync(getApplication())
        }
    }

    fun onPhotoCaptured(localPath: String) {
        val dateStr = _selectedDate.value.toString()
        db.addPhoto(dateStr, localPath)
        DriveSyncWorker.enqueueSync(getApplication())
    }

    fun deletePhoto(photo: PhotoQueueItem) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { File(photo.localPath).delete() }
            db.deletePhoto(photo.date, photo.localPath)

            val driveFileId = photo.driveFileId
            if (driveFileId != null) {
                val androidAccount = driveClient.getSignedInAccount()?.account
                if (androidAccount != null) {
                    val tokenRes = driveClient.getAccessToken(androidAccount)
                    if (tokenRes is DriveResult.Success) {
                        driveClient.deleteFile(tokenRes.data, driveFileId)
                    }
                }
            }
            DriveSyncWorker.enqueueSync(getApplication())
        }
    }

    fun onGoogleSignInResult(account: GoogleSignInAccount?, errorMessage: String? = null) {
        viewModelScope.launch {
            if (account == null) {
                _syncStatus.value = errorMessage ?: "Google sign-in cancelled."
                return@launch
            }
            prefs.setDriveAccountEmail(account.email)
            syncDriveNow()
        }
    }

    fun disconnectGoogleDrive() {
        viewModelScope.launch {
            driveClient.getSignInClient().signOut()
            prefs.setDriveAccountEmail(null)
            _syncStatus.value = "Disconnected from Google Drive"
        }
    }

    fun clearConsentIntent() {
        _consentIntent.value = null
    }

    fun syncDriveNow() {
        viewModelScope.launch {
            val account = driveClient.getSignedInAccount()
            val androidAccount = account?.account
            if (account == null || androidAccount == null) {
                _syncStatus.value = "Please connect Google Drive first."
                return@launch
            }
            _isSyncing.value = true
            when (val tokenRes = driveClient.getAccessToken(androidAccount)) {
                is DriveResult.Success -> {
                    val pending = db.getPendingPhotos().map { it.localPath to it.date }
                    val res = driveClient.syncHistoryAndPhotos(
                        token = tokenRes.data,
                        localRecords = db.getAllRecords(),
                        pendingPhotos = pending,
                        onPhotoUploaded = { path, fileId -> db.markPhotoUploaded(path, fileId) },
                        onRemoteMerged = { remote -> db.mergeRemoteRecords(remote) },
                    )
                    when (res) {
                        is DriveResult.Success -> {
                            prefs.setLastDriveSyncMs(System.currentTimeMillis())
                            _syncStatus.value = "Synced successfully (${res.data} photo(s) uploaded)."
                        }
                        is DriveResult.Error -> _syncStatus.value = res.message
                        is DriveResult.NeedsConsent -> _consentIntent.value = res.intent
                    }
                }
                is DriveResult.NeedsConsent -> _consentIntent.value = tokenRes.intent
                is DriveResult.Error -> _syncStatus.value = tokenRes.message
            }
            _isSyncing.value = false
        }
    }

    fun testAlarmOrNotificationNow(slot: RoutineSlot, mode: AlertMode) {
        val intent = Intent(getApplication(), ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_PRIMARY_TRIGGER
            putExtra(ReminderReceiver.EXTRA_SLOT, slot.name)
            putExtra(ReminderReceiver.EXTRA_MODE, mode.name)
            putExtra(ReminderReceiver.EXTRA_IS_TEST, true)
        }
        getApplication<Application>().sendBroadcast(intent)
    }

    fun testFollowUpMessageNow(slot: RoutineSlot, attempt: Int) {
        val intent = Intent(getApplication(), ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_FOLLOWUP_TRIGGER
            putExtra(ReminderReceiver.EXTRA_SLOT, slot.name)
            putExtra(ReminderReceiver.EXTRA_DATE, LocalDate.now().toString())
            putExtra(ReminderReceiver.EXTRA_ATTEMPT, attempt)
            putExtra(ReminderReceiver.EXTRA_IS_TEST, true)
        }
        getApplication<Application>().sendBroadcast(intent)
    }

    fun buildShareBackupIntent(): Intent {
        val app = getApplication<Application>()
        val json = Json { prettyPrint = true }
        val payload = DriveSyncHistoryPayload(
            exportedAtEpochMs = System.currentTimeMillis(),
            records = db.getAllRecords(),
        )
        val exportFile = File(app.filesDir, "Gloxy_Backup_${LocalDate.now()}.json")
        exportFile.writeText(json.encodeToString(payload))
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", exportFile)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Gloxy Daily Backup (${LocalDate.now()})")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildSharePhotoIntent(localPath: String): Intent {
        val app = getApplication<Application>()
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", File(localPath))
        return Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun activeStepsFor(slot: RoutineSlot) = RoutineCatalogue.stepsForSlot(slot)
}
