package com.glowroutine.app.notifications

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.glowroutine.app.MainActivity
import com.glowroutine.app.R
import com.glowroutine.app.data.local.GlowDatabaseHelper
import com.glowroutine.app.data.local.PreferencesManager
import com.glowroutine.app.data.local.RoutineCatalogue
import com.glowroutine.app.data.model.RoutineSchedule
import com.glowroutine.app.data.model.DailyTaskPolicy
import com.glowroutine.app.data.model.RoutineSlot
import com.glowroutine.app.ui.alarm.AlarmRingingActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class ActiveAlarmState(
    val slot: RoutineSlot,
    val remainingSteps: Int,
    val timeText: String,
    val isTest: Boolean,
    val taskSummary: String = "",
)

class AlarmService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var screenWakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var overlayView: View? = null
    private var pulseAnimator: ObjectAnimator? = null
    private var currentSlot: RoutineSlot = RoutineSlot.MORNING
    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoStopRunnable = Runnable { stopAlarmInternal(openRoutine = false) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensureCreated(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_ALARM
        when (action) {
            ACTION_STOP_ALARM -> {
                stopAlarmInternal(openRoutine = false)
                return START_NOT_STICKY
            }

            ACTION_STOP_AND_OPEN -> {
                stopAlarmInternal(openRoutine = true)
                return START_NOT_STICKY
            }

            ACTION_START_ALARM -> {
                val slotName = intent?.getStringExtra(ReminderReceiver.EXTRA_SLOT)
                val slot = slotName?.let { runCatching { RoutineSlot.valueOf(it) }.getOrNull() }
                    ?: RoutineSlot.MORNING
                val isTest = intent?.getBooleanExtra(ReminderReceiver.EXTRA_IS_TEST, false) ?: false
                val skipUi = intent?.getBooleanExtra(EXTRA_SKIP_UI, false) ?: false
                val remainingExtra = intent?.getIntExtra(EXTRA_REMAINING_STEPS, -1) ?: -1

                currentSlot = slot
                acquireWakeLock()
                releaseHandoffWakeLock()

                // Satisfy startForegroundService() contract immediately before any checks.
                val initialRemaining = if (remainingExtra >= 0) {
                    remainingExtra
                } else {
                    RoutineCatalogue.stepsForSlot(slot).size
                }
                startForegroundWithNotification(slot, initialRemaining, isTest)

                val remaining = if (isTest) {
                    if (remainingExtra > 0) remainingExtra else RoutineCatalogue.stepsForSlot(slot).size
                } else {
                    computeRemainingSteps(slot)
                }

                if (!isTest && remaining == 0) {
                    stopAlarmInternal(openRoutine = false)
                    return START_NOT_STICKY
                }

                val alreadyRinging = _ringingState.value != null
                val taskSummary = computeTaskSummary(slot)
                val timeText = LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a"))
                _ringingState.value = ActiveAlarmState(
                    slot = slot,
                    remainingSteps = remaining,
                    timeText = timeText,
                    isTest = isTest,
                    taskSummary = taskSummary,
                )

                // Refresh notification with accurate remaining count & daily task summary.
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(
                    ReminderScheduler.primaryNotificationId(slot),
                    buildAlarmNotification(slot, remaining, isTest, taskSummary),
                )

                if (!alreadyRinging || mediaPlayer == null) {
                    val extraSoundId = intent?.getStringExtra(ReminderReceiver.EXTRA_ALARM_SOUND_ID)
                    val extraCustomUri = intent?.getStringExtra(ReminderReceiver.EXTRA_CUSTOM_ALARM_URI)
                    val extraCustomName = intent?.getStringExtra(ReminderReceiver.EXTRA_CUSTOM_ALARM_NAME)
                    val schedule = if (extraSoundId != null) {
                        RoutineSchedule(
                            slot = slot,
                            hour = 0,
                            minute = 0,
                            enabled = true,
                            alertMode = com.glowroutine.app.data.model.AlertMode.ALARM,
                            alarmSoundId = extraSoundId,
                            customAlarmUri = extraCustomUri,
                            customAlarmName = extraCustomName,
                        )
                    } else {
                        runCatching {
                            runBlocking { PreferencesManager(this@AlarmService).getSchedules()[slot] }
                        }.getOrNull()
                    }
                    startAlarmAudio(schedule)
                    startAlarmVibration()
                }

                mainHandler.removeCallbacks(autoStopRunnable)
                mainHandler.postDelayed(autoStopRunnable, AUTO_STOP_TIMEOUT_MS)

                if (!skipUi) {
                    wakeScreenIfNeeded()
                    presentAlarmUi(slot, remaining, timeText, isTest, taskSummary)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun computeRemainingSteps(slot: RoutineSlot): Int {
        return runCatching {
            val db = GlowDatabaseHelper(this)
            val record = db.getOrCreateRecord(LocalDate.now().toString())
            val requiredIds = RoutineCatalogue.stepsForSlot(slot).map { it.id }
            requiredIds.count { !record.completedStepIds.contains(it) }
        }.getOrElse { RoutineCatalogue.stepsForSlot(slot).size }
    }

    private fun computeTaskSummary(slot: RoutineSlot): String {
        return runCatching {
            val db = GlowDatabaseHelper(this)
            when (slot) {
                RoutineSlot.MORNING -> {
                    val todayRecord = db.getOrCreateRecord(LocalDate.now().toString())
                    DailyTaskPolicy.buildMorningTaskOverlayDetail(todayRecord.plannedTasks)
                }

                RoutineSlot.EVENING -> {
                    val tomorrowRecord = db.getOrCreateRecord(LocalDate.now().plusDays(1).toString())
                    DailyTaskPolicy.buildEveningPlanSummary(tomorrowRecord.plannedTasks)
                }

                RoutineSlot.MIDDAY -> ""
            }
        }.getOrDefault("")
    }

    private fun startForegroundWithNotification(
        slot: RoutineSlot,
        remaining: Int,
        isTest: Boolean,
    ) {
        val notification = buildAlarmNotification(slot, remaining, isTest, "")
        val notificationId = ReminderScheduler.primaryNotificationId(slot)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                notificationId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(notificationId, notification)
        }
    }

    private fun buildAlarmNotification(
        slot: RoutineSlot,
        remaining: Int,
        isTest: Boolean,
        taskSummary: String = "",
    ): Notification {
        val slotLabel = slotDisplayName(slot)
        val title = if (isTest) "$slotLabel Alarm (Test)" else "$slotLabel Alarm"
        val stepsPart = if (remaining == 1) "1 skincare step waiting" else "$remaining skincare steps waiting"
        val body = if (taskSummary.isNotBlank()) {
            "$stepsPart • ${taskSummary.replace("\n", " — ")}"
        } else {
            "$stepsPart — tap Turn Off or start your routine."
        }

        val fullScreenIntent = Intent(this, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(ReminderReceiver.EXTRA_SLOT, slot.name)
            putExtra(EXTRA_REMAINING_STEPS, remaining)
            putExtra(ReminderReceiver.EXTRA_IS_TEST, isTest)
            if (taskSummary.isNotBlank()) putExtra(EXTRA_TASK_SUMMARY, taskSummary)
        }
        val fullScreenPi = PendingIntent.getActivity(
            this,
            800 + slot.ordinal,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, AlarmService::class.java).apply {
            action = ACTION_STOP_ALARM
        }
        val stopPi = PendingIntent.getService(
            this,
            820 + slot.ordinal,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val startRoutineIntent = Intent(this, AlarmService::class.java).apply {
            action = ACTION_STOP_AND_OPEN
        }
        val startRoutinePi = PendingIntent.getService(
            this,
            840 + slot.ordinal,
            startRoutineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, NotificationChannels.CHANNEL_ALARM_SERVICE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setFullScreenIntent(fullScreenPi, true)
            .setContentIntent(fullScreenPi)
            .addAction(0, if (slot == RoutineSlot.EVENING) "Start & Plan" else "Start Routine", startRoutinePi)
            .addAction(0, "Turn Off", stopPi)
            .setDeleteIntent(stopPi)
            .build()
    }

    private fun presentAlarmUi(
        slot: RoutineSlot,
        remaining: Int,
        timeText: String,
        isTest: Boolean,
        taskSummary: String = "",
    ) {
        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        val isLockedOrScreenOff = keyguardManager.isKeyguardLocked || !powerManager.isInteractive
        val canDrawOverlays = Settings.canDrawOverlays(this)

        if (!isLockedOrScreenOff && canDrawOverlays) {
            showOverlay(slot, remaining, timeText, isTest, taskSummary)
            return
        }

        // Launch full-screen activity for lock screen or when overlay permission is not granted.
        val activityIntent = Intent(this, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION
            putExtra(ReminderReceiver.EXTRA_SLOT, slot.name)
            putExtra(EXTRA_REMAINING_STEPS, remaining)
            putExtra(ReminderReceiver.EXTRA_IS_TEST, isTest)
            if (taskSummary.isNotBlank()) putExtra(EXTRA_TASK_SUMMARY, taskSummary)
        }
        runCatching { startActivity(activityIntent) }
    }

    private fun showOverlay(
        slot: RoutineSlot,
        remaining: Int,
        timeText: String,
        isTest: Boolean,
        taskSummary: String = "",
    ) {
        mainHandler.post {
            removeOverlay()
            val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.CENTER
            }

            val root = buildOverlayView(slot, remaining, timeText, isTest, taskSummary)
            val attached = runCatching {
                windowManager.addView(root, params)
                overlayView = root
            }.isSuccess

            if (!attached) {
                val activityIntent = Intent(this, AlarmRingingActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(ReminderReceiver.EXTRA_SLOT, slot.name)
                    putExtra(EXTRA_REMAINING_STEPS, remaining)
                    putExtra(ReminderReceiver.EXTRA_IS_TEST, isTest)
                    if (taskSummary.isNotBlank()) putExtra(EXTRA_TASK_SUMMARY, taskSummary)
                }
                runCatching { startActivity(activityIntent) }
            }
        }
    }

    private fun buildOverlayView(
        slot: RoutineSlot,
        remaining: Int,
        timeText: String,
        isTest: Boolean,
        taskSummary: String = "",
    ): View {
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        val root = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#C9658F"),
                    Color.parseColor("#9F77B3"),
                    Color.parseColor("#6B70AE"),
                ),
            )
            setPadding(dp(28), dp(28), dp(28), dp(28))
            isClickable = true
            isFocusable = true
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val iconCircle = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(56, 255, 255, 255))
            }
        }
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_notification)
            setColorFilter(Color.WHITE)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        iconCircle.addView(
            icon,
            FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER),
        )
        column.addView(iconCircle, LinearLayout.LayoutParams(dp(92), dp(92)))

        pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
            iconCircle,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.12f, 1f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.12f, 1f),
        ).apply {
            duration = 1100L
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }

        val timeView = TextView(this).apply {
            text = timeText
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, 0)
        }
        column.addView(timeView)

        val titleSuffix = if (isTest) " (Test)" else ""
        val titleView = TextView(this).apply {
            text = "${slotDisplayName(slot)} Time$titleSuffix"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        column.addView(titleView)

        val stepsText = if (remaining == 1) "1 step waiting." else "$remaining steps waiting."
        val subtitleView = TextView(this).apply {
            text = "$stepsText Until you check off every step, reminders will repeat every 15 minutes (max 4 times)."
            setTextColor(Color.argb(232, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(10), dp(8), 0)
        }
        column.addView(subtitleView)

        if (taskSummary.isNotBlank()) {
            val taskCard = TextView(this).apply {
                text = taskSummary
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(10), dp(16), dp(10))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(16).toFloat()
                    setColor(Color.argb(54, 255, 255, 255))
                }
            }
            val taskParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(16)
                leftMargin = dp(6)
                rightMargin = dp(6)
            }
            column.addView(taskCard, taskParams)
        }

        val startButton = TextView(this).apply {
            text = if (slot == RoutineSlot.EVENING) "Turn Off & Plan Tomorrow" else "Turn Off & Start Routine"
            setTextColor(Color.parseColor("#9D4B74"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(28).toFloat()
                setColor(Color.WHITE)
            }
            setOnClickListener { stopAlarmInternal(openRoutine = true) }
        }
        val startParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(54),
        ).apply { topMargin = dp(40) }
        column.addView(startButton, startParams)

        val turnOffButton = TextView(this).apply {
            text = "Turn Off Alarm"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(28).toFloat()
                setColor(Color.TRANSPARENT)
                setStroke(dp(2), Color.argb(210, 255, 255, 255))
            }
            setOnClickListener { stopAlarmInternal(openRoutine = false) }
        }
        val turnOffParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(50),
        ).apply { topMargin = dp(14) }
        column.addView(turnOffButton, turnOffParams)

        root.addView(
            column,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        return root
    }

    private fun removeOverlay() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        val view = overlayView ?: return
        overlayView = null
        runCatching {
            val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            windowManager.removeView(view)
        }
    }

    private fun startAlarmAudio(schedule: RoutineSchedule?) {
        stopAlarmAudio()

        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(alarmAttrs)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener { }
                .build()
            am.requestAudioFocus(focusRequest)
            audioFocusRequest = focusRequest
        }

        val candidates: List<Uri> = SoundCatalogue.alarmUriCandidates(this, schedule)

        for (uri in candidates) {
            val started = runCatching {
                val player = MediaPlayer().apply {
                    setAudioAttributes(alarmAttrs)
                    setDataSource(this@AlarmService, uri)
                    isLooping = true
                    prepare()
                    start()
                }
                mediaPlayer = player
            }.isSuccess
            if (started) return
        }
    }

    private fun stopAlarmAudio() {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null

        audioFocusRequest?.let { req ->
            runCatching {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.abandonAudioFocusRequest(req)
            }
        }
        audioFocusRequest = null
    }

    private fun startAlarmVibration() {
        stopAlarmVibration()
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator = vib
            val pattern = longArrayOf(0, 600, 400, 600, 600)
            val effect = VibrationEffect.createWaveform(pattern, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vib.vibrate(effect, attrs)
            } else {
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vib.vibrate(effect, audioAttrs)
            }
        }
    }

    private fun stopAlarmVibration() {
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "glowroutine:AlarmWakeLock",
            ).apply {
                setReferenceCounted(false)
                acquire(AUTO_STOP_TIMEOUT_MS + 30_000L)
            }
        }
    }

    private fun wakeScreenIfNeeded() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isInteractive) {
                @Suppress("DEPRECATION")
                screenWakeLock = pm.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                        PowerManager.ACQUIRE_CAUSES_WAKEUP or
                        PowerManager.ON_AFTER_RELEASE,
                    "glowroutine:AlarmScreenWakeLock",
                ).apply {
                    setReferenceCounted(false)
                    acquire(15_000L)
                }
            }
        }
    }

    private fun releaseWakeLock() {
        releaseHandoffWakeLock()
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
        runCatching {
            if (screenWakeLock?.isHeld == true) {
                screenWakeLock?.release()
            }
        }
        screenWakeLock = null
    }

    private fun stopAlarmInternal(openRoutine: Boolean) {
        mainHandler.removeCallbacks(autoStopRunnable)
        removeOverlay()
        stopAlarmAudio()
        stopAlarmVibration()
        _ringingState.value = null

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(ReminderScheduler.primaryNotificationId(currentSlot))

        if (openRoutine) {
            runCatching {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        if (currentSlot == RoutineSlot.EVENING) {
                            putExtra(MainActivity.EXTRA_OPEN_PLAN_TOMORROW, true)
                        }
                    }
                )
            }
        }

        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(autoStopRunnable)
        removeOverlay()
        stopAlarmAudio()
        stopAlarmVibration()
        _ringingState.value = null
        releaseWakeLock()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_ALARM = "com.glowroutine.app.ACTION_START_ALARM"
        const val ACTION_STOP_ALARM = "com.glowroutine.app.ACTION_STOP_ALARM"
        const val ACTION_STOP_AND_OPEN = "com.glowroutine.app.ACTION_STOP_AND_OPEN"
        const val EXTRA_SKIP_UI = "extra_skip_ui"
        const val EXTRA_REMAINING_STEPS = "extra_remaining_steps"
        const val EXTRA_TASK_SUMMARY = "extra_task_summary"
        private const val AUTO_STOP_TIMEOUT_MS = 10 * 60 * 1000L

        private val _ringingState = MutableStateFlow<ActiveAlarmState?>(null)
        val ringingState: StateFlow<ActiveAlarmState?> = _ringingState.asStateFlow()

        @Volatile
        private var handoffWakeLock: PowerManager.WakeLock? = null

        /**
         * Acquired synchronously in ReminderReceiver.onReceive() so the CPU cannot drop back
         * into deep sleep/Doze before AlarmService.onStartCommand() finishes initializing audio.
         */
        fun acquireHandoffWakeLock(context: Context) {
            runCatching {
                val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
                val wl = handoffWakeLock ?: pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "glowroutine:AlarmHandoffWakeLock",
                ).apply {
                    setReferenceCounted(false)
                    handoffWakeLock = this
                }
                wl.acquire(60_000L)
            }
        }

        fun releaseHandoffWakeLock() {
            runCatching {
                if (handoffWakeLock?.isHeld == true) {
                    handoffWakeLock?.release()
                }
            }
        }

        fun start(
            context: Context,
            slot: RoutineSlot,
            remainingSteps: Int = -1,
            isTest: Boolean = false,
            skipUi: Boolean = false,
            alarmSoundId: String? = null,
            customAlarmUri: String? = null,
            customAlarmName: String? = null,
        ) {
            acquireHandoffWakeLock(context)
            val intent = Intent(context, AlarmService::class.java).apply {
                action = ACTION_START_ALARM
                putExtra(ReminderReceiver.EXTRA_SLOT, slot.name)
                putExtra(EXTRA_REMAINING_STEPS, remainingSteps)
                putExtra(ReminderReceiver.EXTRA_IS_TEST, isTest)
                putExtra(EXTRA_SKIP_UI, skipUi)
                if (alarmSoundId != null) putExtra(ReminderReceiver.EXTRA_ALARM_SOUND_ID, alarmSoundId)
                if (customAlarmUri != null) putExtra(ReminderReceiver.EXTRA_CUSTOM_ALARM_URI, customAlarmUri)
                if (customAlarmName != null) putExtra(ReminderReceiver.EXTRA_CUSTOM_ALARM_NAME, customAlarmName)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context, openRoutine: Boolean = false) {
            val intent = Intent(context, AlarmService::class.java).apply {
                action = if (openRoutine) ACTION_STOP_AND_OPEN else ACTION_STOP_ALARM
            }
            runCatching { context.startService(intent) }
        }

        fun slotDisplayName(slot: RoutineSlot): String = when (slot) {
            RoutineSlot.MORNING -> "Morning Skincare"
            RoutineSlot.MIDDAY -> "Midday SPF Reapply"
            RoutineSlot.EVENING -> "Evening Skincare"
        }
    }
}

