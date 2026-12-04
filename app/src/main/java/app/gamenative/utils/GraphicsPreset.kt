package app.gamenative.utils

import android.content.Context
import java.io.File

/**
 * The "Graphics" choice on the launcher: three sets of the game's own graphics settings.
 *
 * A preset is written into Config.wtf once, at the first launch after it was picked. After that
 * the settings belong to the player again: anything changed in the game's Graphics menu stays.
 * "Unchanged" (the default) never writes anything, so picking it does not undo an earlier preset.
 *
 * Only the game's quality settings are touched. Resolution, render scale and the frame cap are
 * left alone (the launcher handles those elsewhere), and so are texture resolution (already at
 * its highest) and spell density (it changes what a player can see in a fight).
 */
enum class GraphicsPreset(val label: String, private val level: Int) {
    UNCHANGED("Unchanged", -1),
    BATTERY("Battery", 0),
    BALANCED("Balanced", 1),
    QUALITY("Quality", 2);

    fun next(): GraphicsPreset = entries[(ordinal + 1) % entries.size]

    /** The settings of this preset, in the order they are written. Empty for [UNCHANGED]. */
    internal fun settings(): List<Pair<String, String>> {
        if (level < 0) return emptyList()
        fun pick(battery: Int, balanced: Int, quality: Int) = listOf(battery, balanced, quality)[level].toString()
        // The game's Graphics menu levels (the menu shows them one higher: 0 here is "1" there).
        val menu = listOf(
            "ViewDistance" to pick(0, 3, 5),
            "EnvironmentDetail" to pick(0, 3, 5),
            "GroundClutter" to pick(0, 3, 5),
            "ShadowQuality" to pick(0, 1, 2),
            "LiquidDetail" to pick(0, 1, 2),
            "ParticleDensity" to pick(1, 3, 4),
            "SSAO" to pick(0, 0, 2),
            "DepthEffects" to pick(0, 0, 2),
        )
        // The values the launcher's own defaults spell out directly. They are written after the menu
        // levels with matching strength, so the two never pull in different directions.
        val farclip = pick(1200, 2500, 4000)
        val direct = listOf(
            "farclip" to farclip,
            "horizonClip" to farclip,
            "RAIDfarclip" to farclip,
            "RAIDhorizonClip" to farclip,
            "shadowMode" to pick(0, 1, 2),
            "groundEffectDensity" to pick(16, 64, 128),
            // 1 = trilinear, 4 = 8x and 5 = 16x anisotropic: sharper ground and walls at a distance.
            "textureFilteringMode" to pick(1, 4, 5),
            // 0 = none, 2 = FXAA high: smooths edges for very little work.
            "ffxAntiAliasingMode" to pick(0, 2, 2),
        )
        // The menu keeps one set for the open world and one for raids and battlegrounds.
        return menu.map { (name, value) -> "graphics$name" to value } +
            menu.map { (name, value) -> "raidGraphics$name" to value } +
            direct
    }

    /**
     * [lines] of a Config.wtf with this preset's settings put in. Lines of other settings keep
     * their place and text; the preset's own lines are replaced and moved to the end.
     */
    fun applyTo(lines: List<String>): List<String> {
        val settings = settings()
        if (settings.isEmpty()) return lines
        val names = settings.map { it.first.lowercase() }.toSet()
        fun settingName(line: String): String? =
            line.trim().takeIf { it.startsWith("SET ", ignoreCase = true) }
                ?.substring(4)?.trim()?.substringBefore(' ')?.lowercase()
        return lines.filterNot { settingName(it) in names } + settings.map { (name, value) -> "SET $name \"$value\"" }
    }

    companion object {
        private const val PREFS = "wow_forever"

        private fun key(game: String) = "graphics_preset_$game"
        private fun pendingKey(game: String) = "graphics_preset_pending_$game"

        /** The preset shown on the launcher for [game] (a WowFlavor name). */
        fun get(context: Context, game: String): GraphicsPreset {
            val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(game), null)
            return entries.firstOrNull { it.name == name } ?: UNCHANGED
        }

        /** Remembers [preset] for [game], to be written into the game's settings at the next launch. */
        fun set(context: Context, game: String, preset: GraphicsPreset) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(key(game), preset.name)
                .putBoolean(pendingKey(game), preset != UNCHANGED)
                .apply()
        }

        /**
         * Writes a newly picked preset into [configWtf]. Does nothing when no preset is waiting or
         * the file does not exist yet (the preset then waits for the next launch).
         */
        fun applyPending(context: Context, game: String, configWtf: File) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(pendingKey(game), false)) return
            val preset = get(context, game)
            if (preset != UNCHANGED) {
                if (!configWtf.isFile) return
                val original = configWtf.readLines()
                val updated = preset.applyTo(original)
                if (updated != original) configWtf.writeText(updated.joinToString("\n") + "\n")
            }
            prefs.edit().putBoolean(pendingKey(game), false).apply()
        }
    }
}
