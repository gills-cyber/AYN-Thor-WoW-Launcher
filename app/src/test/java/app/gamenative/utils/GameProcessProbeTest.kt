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

    @Test
    fun aGameSeenEarlierInTheSessionCountsAsSeen() {
        val detector = GameProcessProbe.ExitDetector(seenBefore = true)
        assertFalse(detector.onSnapshot(emptySet()))
        assertTrue(detector.onSnapshot(emptySet()))
    }

    @Test
    fun readsProcessStateFromStat() {
        val rest = " 1 1 1 0 -1 4194560 100 0 0 0 5 3 0 0 20 0 THREADS 0 1234 100000 200"
        fun stat(state: String, threads: Int) = "4321 (Wow (x) y.exe) $state" + rest.replace("THREADS", threads.toString())
        assertTrue(GameProcessProbe.isAliveStat(stat("S", 40)))
        assertTrue(GameProcessProbe.isAliveStat(stat("R", 1)))
        // Finished and waiting to be collected.
        assertFalse(GameProcessProbe.isAliveStat(stat("Z", 1)))
        // Main thread ended, other threads still running.
        assertTrue(GameProcessProbe.isAliveStat(stat("Z", 3)))
        assertFalse(GameProcessProbe.isAliveStat(""))
    }
}
