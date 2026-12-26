package com.glowroutine.app.notifications

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.glowroutine.app.R

enum class RewardCue {
    STEP_TICK,
    BLOCK_COMPLETE,
    ALL_DAY_COMPLETE,
}

/**
 * Low-latency SoundPool wrapper for instant dopamine reward chimes when checking off
 * individual skincare steps, finishing a full routine block, or completing the whole day.
 */
class RewardSoundPlayer(context: Context) {

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val loadedIds = mutableSetOf<Int>()
    private val tickId: Int
    private val blockId: Int
    private val allDayId: Int

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                synchronized(loadedIds) { loadedIds.add(sampleId) }
            }
        }
        tickId = soundPool.load(context.applicationContext, R.raw.sfx_step_tick, 1)
        blockId = soundPool.load(context.applicationContext, R.raw.sfx_block_complete, 1)
        allDayId = soundPool.load(context.applicationContext, R.raw.sfx_all_day_complete, 1)
    }

    fun play(cue: RewardCue) {
        val sampleId = when (cue) {
            RewardCue.STEP_TICK -> tickId
            RewardCue.BLOCK_COMPLETE -> blockId
            RewardCue.ALL_DAY_COMPLETE -> allDayId
        }
        val ready = synchronized(loadedIds) { loadedIds.contains(sampleId) }
        if (!ready) return
        val volume = when (cue) {
            RewardCue.STEP_TICK -> 0.85f
            RewardCue.BLOCK_COMPLETE -> 0.95f
            RewardCue.ALL_DAY_COMPLETE -> 1.0f
        }
        runCatching {
            soundPool.play(sampleId, volume, volume, 1, 0, 1.0f)
        }
    }

    fun release() {
        runCatching { soundPool.release() }
    }
}
