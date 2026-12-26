package com.glowroutine.app

import com.glowroutine.app.update.AppUpdatePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdatePolicyTest {

    @Test
    fun `normalizes github repo inputs cleanly`() {
        assertEquals("aditya/GlowRoutine", AppUpdatePolicy.normalizeRepo("aditya/GlowRoutine"))
        assertEquals("aditya/GlowRoutine", AppUpdatePolicy.normalizeRepo("https://github.com/aditya/GlowRoutine"))
        assertEquals("aditya/GlowRoutine", AppUpdatePolicy.normalizeRepo("https://github.com/aditya/GlowRoutine.git/"))
        assertNull(AppUpdatePolicy.normalizeRepo("not a repo"))
        assertNull(AppUpdatePolicy.normalizeRepo(""))
    }

    @Test
    fun `compares semantic version tags accurately`() {
        assertTrue(AppUpdatePolicy.isNewerVersion("v1.1", "1.0"))
        assertTrue(AppUpdatePolicy.isNewerVersion("v3.14", "1.1"))
        assertTrue(AppUpdatePolicy.isNewerVersion("v3.15", "3.14"))
        assertTrue(AppUpdatePolicy.isNewerVersion("v4.0", "3.15"))
        assertTrue(AppUpdatePolicy.isNewerVersion("v1.0.1", "1.0"))
        assertTrue(AppUpdatePolicy.isNewerVersion("v2.0.0", "1.9.9"))
        assertFalse(AppUpdatePolicy.isNewerVersion("v3.14", "3.14"))
        assertFalse(AppUpdatePolicy.isNewerVersion("v1.0", "1.0"))
        assertFalse(AppUpdatePolicy.isNewerVersion("v1.0.0", "1.0"))
        assertFalse(AppUpdatePolicy.isNewerVersion("v0.9", "1.0"))
    }

    @Test
    fun `selects Gloxy APK asset first then any APK`() {
        val assets = listOf(
            Triple("notes.txt", "https://example.com/notes.txt", 10L),
            Triple("app-debug.apk", "https://example.com/app-debug.apk", 20L),
            Triple("Gloxy-debug.apk", "https://example.com/Gloxy-debug.apk", 20L),
        )
        assertEquals("Gloxy-debug.apk", AppUpdatePolicy.selectBestApkAsset(assets)?.first)

        val fallback = listOf(
            Triple("notes.txt", "https://example.com/notes.txt", 10L),
            Triple("custom.apk", "https://example.com/custom.apk", 20L),
        )
        assertEquals("custom.apk", AppUpdatePolicy.selectBestApkAsset(fallback)?.first)
        assertNull(AppUpdatePolicy.selectBestApkAsset(listOf(Triple("notes.txt", "u", 10L))))
    }
}
