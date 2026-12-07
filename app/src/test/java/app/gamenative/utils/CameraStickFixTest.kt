package app.gamenative.utils

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraStickFixTest {
    @Test
    fun installsAddonForTheGameVersion() {
        val dir = Files.createTempDirectory("camfix").toFile()
        try {
            CameraStickFix.prepare(dir, "12.0.1.65432")
            val addon = File(dir, "Interface/AddOns/${CameraStickFix.ADDON}")
            val toc = File(addon, "${CameraStickFix.ADDON}.toc").readText()
            assertTrue(toc.startsWith("## Interface: 120001, "))
            assertTrue(toc.trimEnd().endsWith("${CameraStickFix.ADDON}.lua"))
            val lua = File(addon, "${CameraStickFix.ADDON}.lua").readText()
            assertTrue(lua.contains("SetGamePadFreeLook"))
            assertFalse(lua.lines().any { it.trimStart().startsWith("|") && !it.contains("cffffd100") })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun skipsWhenVersionIsUnreadable() {
        val dir = Files.createTempDirectory("camfix").toFile()
        try {
            CameraStickFix.prepare(dir, null)
            assertFalse(File(dir, "Interface/AddOns/${CameraStickFix.ADDON}").exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
