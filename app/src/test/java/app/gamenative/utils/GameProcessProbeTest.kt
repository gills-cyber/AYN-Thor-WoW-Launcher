package app.gamenative.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameProcessProbeTest {
    private val target = GameProcessProbe.normalize("G:\\_forever_\\WowForever-arm64.exe")

    @Test
    fun normalizesPaths() {
        assertEquals("wowforever-arm64", target)
        assertEquals("wow", GameProcessProbe.normalize("\"Z:/games/Wow.EXE\""))
    }

    @Test
    fun recognizesTheGameItself() {
        assertTrue(GameProcessProbe.isGameCommandLine(listOf("G:\\_forever_\\WowForever-arm64.exe"), target))
        assertTrue(GameProcessProbe.isGameCommandLine(listOf("G:\\_forever_\\WowForever-arm64.exe", "-launch"), target))
        assertTrue(GameProcessProbe.isGameCommandLine(listOf("G:\\_forever_\\WowForever-arm64.exe -launch"), target))
        assertTrue(GameProcessProbe.isGameCommandLine(listOf("/data/wine/bin/wine", "G:\\_forever_\\WowForever-arm64.exe"), target))
    }

    @Test
    fun ignoresTheDesktopHostAndHelpers() {
        val game = "G:\\_forever_\\WowForever-arm64.exe"
        assertFalse(GameProcessProbe.isGameCommandLine(listOf("C:\\windows\\system32\\explorer.exe", "/desktop=shell,1920x1080", game), target))
        assertFalse(GameProcessProbe.isGameCommandLine(listOf("/data/wine/bin/wine", "explorer", "/desktop=shell,1920x1080", game), target))
        assertFalse(GameProcessProbe.isGameCommandLine(listOf("C:\\windows\\system32\\explorer.exe /desktop=shell,1920x1080 $game"), target))
        assertFalse(GameProcessProbe.isGameCommandLine(listOf("G:\\_forever_\\Utils\\WowVoiceProxy.exe", game), target))
        assertFalse(GameProcessProbe.isGameCommandLine(listOf("C:\\windows\\system32\\services.exe"), target))
        assertFalse(GameProcessProbe.isGameCommandLine(listOf("wineserver"), target))
        assertFalse(GameProcessProbe.isGameCommandLine(emptyList(), target))
        assertFalse(GameProcessProbe.isGameCommandLine(listOf(game), ""))
    }

    @Test
    fun exitNeedsTheGameSeenFirstAndTwoMissesInARow() {
        val detector = GameProcessProbe.ExitDetector()
        // Never seen: an empty list proves nothing.
        assertFalse(detector.onSnapshot(emptySet()))
        assertFalse(detector.onSnapshot(emptySet()))
        assertFalse(detector.onSnapshot(setOf(41)))
        assertTrue(detector.seen)
        assertFalse(detector.onSnapshot(emptySet()))
        // Back again: the count starts over.
        assertFalse(detector.onSnapshot(setOf(41)))
        assertFalse(detector.onSnapshot(emptySet()))
        // An unreadable listing is neither a sighting nor a miss.
        assertFalse(detector.onSnapshot(null))
        assertTrue(detector.onSnapshot(emptySet()))
    }
}
