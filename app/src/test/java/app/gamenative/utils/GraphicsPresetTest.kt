package app.gamenative.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphicsPresetTest {
    private val config = listOf(
        "SET gxApi \"D3D11\"",
        "SET farclip \"1200\"",
        "set GRAPHICSSHADOWQUALITY \"5\"",
        "SET maxFPS \"60\"",
        "SET graphicsTextureResolution \"2\"",
        "SET farclipOverride \"1\"",
    )

    @Test
    fun unchangedWritesNothing() {
        assertSame(config, GraphicsPreset.UNCHANGED.applyTo(config))
        assertTrue(GraphicsPreset.UNCHANGED.settings().isEmpty())
    }

    @Test
    fun presetReplacesItsOwnLinesAndKeepsTheRest() {
        val result = GraphicsPreset.BALANCED.applyTo(config)
        // Other settings stay, in order, at the top. A setting whose name only starts like one of ours stays too.
        assertEquals(
            listOf("SET gxApi \"D3D11\"", "SET maxFPS \"60\"", "SET graphicsTextureResolution \"2\"", "SET farclipOverride \"1\""),
            result.take(4),
        )
        assertEquals(1, result.count { it.startsWith("SET farclip ", ignoreCase = true) })
        assertTrue("SET farclip \"2500\"" in result)
        // The old line was found whatever its capitals.
        assertEquals(1, result.count { it.startsWith("SET graphicsShadowQuality ", ignoreCase = true) })
        assertTrue("SET graphicsShadowQuality \"1\"" in result)
        assertTrue("SET raidGraphicsShadowQuality \"1\"" in result)
    }

    @Test
    fun applyingTwiceChangesNothingMore() {
        for (preset in GraphicsPreset.entries) {
            val once = preset.applyTo(config)
            assertEquals(once, preset.applyTo(once))
        }
    }

    @Test
    fun everyPresetSetsTheSameSettingsOnce() {
        val names = GraphicsPreset.BATTERY.settings().map { it.first }
        assertEquals(names.size, names.map { it.lowercase() }.toSet().size)
        assertEquals(names, GraphicsPreset.BALANCED.settings().map { it.first })
        assertEquals(names, GraphicsPreset.QUALITY.settings().map { it.first })
        // Left to the launcher's other code and to the player.
        for (kept in listOf("RenderScale", "maxFPS", "gxApi", "graphicsTextureResolution", "graphicsSpellDensity")) {
            assertFalse(names.any { it.equals(kept, ignoreCase = true) })
        }
    }

    @Test
    fun strongerPresetsNeverLowerASetting() {
        val battery = GraphicsPreset.BATTERY.settings().map { it.second.toInt() }
        val balanced = GraphicsPreset.BALANCED.settings().map { it.second.toInt() }
        val quality = GraphicsPreset.QUALITY.settings().map { it.second.toInt() }
        assertTrue(battery.indices.all { battery[it] <= balanced[it] && balanced[it] <= quality[it] })
        // Never the values the launcher's start-up code treats as leftovers of old versions and resets.
        assertFalse(GraphicsPreset.entries.flatMap { it.settings() }.any { it.first.contains("farclip", true) && it.second == "3000" })
    }

    @Test
    fun cyclesThroughAllChoices() {
        var preset = GraphicsPreset.UNCHANGED
        val seen = (1..4).map { preset.also { preset = preset.next() } }
        assertEquals(GraphicsPreset.entries.toList(), seen)
        assertEquals(GraphicsPreset.UNCHANGED, preset)
    }
}
