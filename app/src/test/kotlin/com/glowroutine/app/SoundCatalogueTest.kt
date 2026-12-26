package com.glowroutine.app

import com.glowroutine.app.notifications.SoundCatalogue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundCatalogueTest {

    @Test
    fun `contains exactly 10 unique prebuilt alarm tracks`() {
        val alarms = SoundCatalogue.alarmTracks
        assertEquals(10, alarms.size)
        assertEquals(10, alarms.map { it.id }.toSet().size)
        assertEquals(10, alarms.map { it.rawResId }.toSet().size)
    }

    @Test
    fun `contains exactly 5 unique notification tunes including skincare time voice`() {
        val tunes = SoundCatalogue.notificationTunes
        assertEquals(5, tunes.size)
        assertEquals(5, tunes.map { it.id }.toSet().size)
        assertEquals(5, tunes.map { SoundCatalogue.notificationChannelId(it.id) }.toSet().size)
        assertTrue(tunes.any { it.isVoice && it.title.contains("Skincare Time", ignoreCase = true) })
    }
}
