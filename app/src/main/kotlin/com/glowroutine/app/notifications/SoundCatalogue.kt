package com.glowroutine.app.notifications

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.RawRes
import com.glowroutine.app.R
import com.glowroutine.app.data.model.RoutineSchedule
import com.glowroutine.app.data.model.RoutineSlot
import java.io.File

data class SoundOption(
    val id: String,
    val title: String,
    val subtitle: String,
    @RawRes val rawResId: Int,
    val isVoice: Boolean = false,
)

object SoundCatalogue {

    val alarmTracks: List<SoundOption> = listOf(
        SoundOption("alarm_morning_breeze", "Morning Breeze", "Warm acoustic chords", R.raw.alarm_morning_breeze),
        SoundOption("alarm_sunrise_bells", "Sunrise Bells", "Sparkling celesta melody", R.raw.alarm_sunrise_bells),
        SoundOption("alarm_gentle_piano", "Gentle Piano", "Soft soothing keys", R.raw.alarm_gentle_piano),
        SoundOption("alarm_lofi_glow", "Lo-Fi Glow", "Cozy chill Rhodes groove", R.raw.alarm_lofi_glow),
        SoundOption("alarm_happy_marimba", "Happy Marimba", "Upbeat wooden bounce", R.raw.alarm_happy_marimba),
        SoundOption("alarm_crystal_harp", "Crystal Harp", "Dreamy harp cascades", R.raw.alarm_crystal_harp),
        SoundOption("alarm_spa_zen", "Spa Zen", "Flute & singing bowls", R.raw.alarm_spa_zen),
        SoundOption("alarm_sunny_acoustic", "Sunny Acoustic", "Cheerful strummed guitar", R.raw.alarm_sunny_acoustic),
        SoundOption("alarm_starlight_synth", "Starlight Synth", "Lush ambient glow", R.raw.alarm_starlight_synth),
        SoundOption("alarm_bright_chime", "Bright Energy", "Crisp pop wake-up chime", R.raw.alarm_bright_chime),
    )

    val notificationTunes: List<SoundOption> = listOf(
        SoundOption(
            id = "notif_skincare_time",
            title = "Skincare Time!",
            subtitle = "Energetic cute voice + sparkle",
            rawResId = R.raw.notif_skincare_time,
            isVoice = true,
        ),
        SoundOption("notif_soft_ding", "Soft Ding", "Clean glassy chime", R.raw.notif_soft_ding),
        SoundOption("notif_bubble_pop", "Bubble Pop", "Playful rising pops", R.raw.notif_bubble_pop),
        SoundOption("notif_sparkle_chime", "Sparkle Chime", "Shimmering harp twinkle", R.raw.notif_sparkle_chime),
        SoundOption("notif_gentle_ping", "Gentle Ping", "Calm warm two-note tone", R.raw.notif_gentle_ping),
    )

    fun findAlarmTrack(id: String): SoundOption? = alarmTracks.firstOrNull { it.id == id }

    fun findNotificationTune(id: String): SoundOption =
        notificationTunes.firstOrNull { it.id == id } ?: notificationTunes.first()

    fun notificationChannelId(soundId: String): String =
        "glow_reminders_${findNotificationTune(soundId).id}"

    fun rawUri(context: Context, @RawRes rawResId: Int): Uri =
        Uri.parse("android.resource://${context.packageName}/$rawResId")

    fun alarmDisplayName(schedule: RoutineSchedule): String = when (schedule.alarmSoundId) {
        RoutineSchedule.CUSTOM_ALARM_SOUND_ID -> schedule.customAlarmName ?: "Custom Ringtone"
        RoutineSchedule.SYSTEM_ALARM_SOUND_ID -> "Device Default Alarm"
        else -> findAlarmTrack(schedule.alarmSoundId)?.title ?: alarmTracks.first().title
    }

    fun notificationDisplayName(schedule: RoutineSchedule): String =
        findNotificationTune(schedule.notificationSoundId).title

    fun alarmUriCandidates(context: Context, schedule: RoutineSchedule?): List<Uri> {
        val list = mutableListOf<Uri>()
        if (schedule != null) {
            when (schedule.alarmSoundId) {
                RoutineSchedule.CUSTOM_ALARM_SOUND_ID -> {
                    schedule.customAlarmUri?.let { raw ->
                        val parsed = if (raw.startsWith("/")) Uri.fromFile(File(raw)) else Uri.parse(raw)
                        list.add(parsed)
                    }
                }

                RoutineSchedule.SYSTEM_ALARM_SOUND_ID -> Unit

                else -> {
                    findAlarmTrack(schedule.alarmSoundId)?.let { track ->
                        list.add(rawUri(context, track.rawResId))
                    }
                }
            }
        } else {
            list.add(rawUri(context, alarmTracks.first().rawResId))
        }

        // Always keep device fallbacks so an alarm can never silently fail.
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let(list::add)
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let(list::add)
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let(list::add)
        return list.distinct()
    }

    /**
     * Copies a user-picked audio file into app-private storage so the alarm keeps ringing
     * reliably after reboots, Doze, or if the original file is moved/deleted.
     */
    fun copyCustomAlarmToInternal(
        context: Context,
        slot: RoutineSlot,
        sourceUri: Uri,
    ): Pair<String, String>? {
        return runCatching {
            val resolver = context.contentResolver
            val displayName = queryDisplayName(context, sourceUri) ?: "Custom Ringtone"
            val ext = displayName.substringAfterLast('.', "").lowercase()
                .takeIf { it in setOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus") }
                ?: "audio"
            val dir = File(context.filesDir, "custom_alarms").apply { mkdirs() }
            // Remove older copies for this slot so storage stays tidy.
            dir.listFiles { f -> f.name.startsWith("custom_alarm_${slot.name.lowercase()}.") }
                ?.forEach { it.delete() }
            val dest = File(dir, "custom_alarm_${slot.name.lowercase()}.$ext")
            resolver.openInputStream(sourceUri)?.use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            if (!dest.exists() || dest.length() == 0L) return null
            dest.absolutePath to displayName
        }.getOrNull()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}

class SoundPreviewPlayer(private val context: Context) {
    private var mediaPlayer: MediaPlayer? = null
    private var currentId: String? = null

    fun isPlaying(id: String): Boolean = currentId == id && mediaPlayer?.isPlaying == true

    fun play(
        id: String,
        uri: Uri,
        isAlarm: Boolean,
        onEnded: () -> Unit = {},
    ) {
        stop()
        val usage = if (isAlarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION
        val started = runCatching {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(
                            if (isAlarm) AudioAttributes.CONTENT_TYPE_MUSIC
                            else AudioAttributes.CONTENT_TYPE_SONIFICATION
                        )
                        .build()
                )
                setDataSource(context, uri)
                isLooping = false
                setOnCompletionListener {
                    stop()
                    onEnded()
                }
                prepare()
                start()
            }
            mediaPlayer = player
            currentId = id
        }.isSuccess
        if (!started) {
            stop()
            onEnded()
        }
    }

    fun stop() {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        currentId = null
    }
}
