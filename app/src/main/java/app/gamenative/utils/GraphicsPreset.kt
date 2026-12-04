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
 *
 * The presets are for Forever and Retail. The Classic clients have a different Graphics menu (some
 * of these settings do not exist there), so the launcher does not offer the choice for them.
 * "Quality" is sized for a handheld: mostly the menu's middle levels, not its top ones.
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
        // null = this preset leaves the setting as it is.
        fun pick(battery: Int?, balanced: Int?, quality: Int?) = listOf(battery, balanced, quality)[level]?.toString()
        // The game's Graphics menu levels. The three sliders show them one higher (0 here is "1" there);
        // the others are lists that start at Low or Disabled.
        val menu = listOf(
            "ViewDistance" to pick(0, 3, 5),
            "EnvironmentDetail" to pick(0, 3, 5),
            "GroundClutter" to pick(0, 3, 5),
            "ShadowQuality" to pick(0, 1, 2),
            "LiquidDetail" to pick(0, 1, 2),
            // Never 0: on some clients that is "Disabled" and hides spell effects.
            "ParticleDensity" to pick(1, 2, 3),
            "SSAO" to pick(0, 0, 2),
            "DepthEffects" to pick(0, 0, 2),
            // Fog and secondary lighting are reported as the most expensive settings of this client.
            // Battery turns them down; the other presets do not raise them.
            "ComputeEffects" to pick(0, null, null),
            "LightMode" to pick(0, null, null),
        )
        // The values the launcher's own defaults spell out directly (CONFIG_DEFAULTS), kept in step with
        // the levels above as far as is known: ground clutter's top menu level is reported as density
        // 48, and shadow mode 1 as the middle shadow levels. The far clip values are an estimate.
        val farclip = pick(1200, 2500, 4000)
        val direct = listOf(
            "farclip" to farclip,
            "horizonClip" to farclip,
            "RAIDfarclip" to farclip,
            "RAIDhorizonClip" to farclip,
            "shadowMode" to pick(0, 1, 1),
            "groundEffectDensity" to pick(16, 32, 48),
            // 3 = 4x and 5 = 16x anisotropic (the game's default): sharper ground and walls at a distance.
            "textureFilteringMode" to pick(3, 5, 5),
            // 0 = none. The other presets keep the game's own choice, which can be better than any fixed one.
            "ffxAntiAliasingMode" to pick(0, null, null),
        )
        // The menu keeps one set for the open world and one for raids and battlegrounds.
        return (
            menu.map { (name, value) -> "graphics$name" to value } +
                menu.map { (name, value) -> "raidGraphics$name" to value } +
                direct
            ).mapNotNull { (name, value) -> value?.let { name to it } }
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

        /** True while a picked preset has not been written into the game's settings yet. */
        fun isPending(context: Context, game: String): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(pendingKey(game), false)

        private fun key(game: String) = "graphics_preset_$game"
        private fun pendingKey(game: String) = "graphics_preset_pending_$game"
        private fun appliedKey(game: String) = "graphics_preset_applied_$game"

        /** The preset shown on the launcher for [game] (a WowFlavor name). */
        fun get(context: Context, game: String): GraphicsPreset {
            val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(game), null)
            return entries.firstOrNull { it.name == name } ?: UNCHANGED
        }

        /**
         * Remembers [preset] for [game], to be written into the game's settings at the next launch.
         * Stepping through the choices and ending on the preset that was written last does not
         * write it again, so settings tuned in the game since then are kept.
         */
        fun set(context: Context, game: String, preset: GraphicsPreset) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.edit()
                .putString(key(game), preset.name)
                .putBoolean(pendingKey(game), preset != UNCHANGED && preset.name != prefs.getString(appliedKey(game), null))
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
            prefs.edit().putBoolean(pendingKey(game), false).putString(appliedKey(game), preset.name).apply()
        }
    }
}
