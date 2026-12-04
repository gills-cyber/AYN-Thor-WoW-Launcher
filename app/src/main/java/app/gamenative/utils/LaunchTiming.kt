package app.gamenative.utils

import android.content.Context
import android.os.SystemClock
import java.util.Locale

/**
 * Measures where the time of a launch goes, from pressing Play to the game's window appearing,
 * and keeps the result of the last launch for the launcher to show. The point is to see which
 * part is worth speeding up without reading logs.
 *
 * A launch has three parts:
 *  - preparing: the launcher's own work before the game screen opens (components, settings, container),
 *  - setting up: opening the game screen and getting the Wine environment ready to start,
 *  - starting: Wine and the game itself, until the game's first window is on screen.
 */
object LaunchTiming {
    private const val PREFS = "wow_forever"
    private const val KEY = "last_launch_timing"

    // All uptime: time the device spends asleep does not count.
    @Volatile private var playAt = 0L
    @Volatile private var stepAt = 0L
    @Volatile private var preparedAt = 0L
    @Volatile private var wineAt = 0L
    @Volatile private var slowestStep = ""
    @Volatile private var slowestStepMs = 0L

    /** Call when Play is pressed (or the launch starts by itself). */
    fun onPlayPressed() {
        val now = SystemClock.uptimeMillis()
        playAt = now
        stepAt = now
        preparedAt = 0L
        wineAt = 0L
        slowestStep = ""
        slowestStepMs = 0L
    }

    /** Call when a preparing step has finished: the time since the previous step (or Play) is booked under [name]. */
    fun step(name: String) {
        if (playAt == 0L) return
        val now = SystemClock.uptimeMillis()
        val took = now - stepAt
        stepAt = now
        if (took > slowestStepMs) {
            slowestStepMs = took
            slowestStep = name
        }
    }

    /** Call when the launcher has finished preparing and hands over to the game screen. */
    fun onPrepared() {
        if (playAt != 0L && preparedAt == 0L) preparedAt = SystemClock.uptimeMillis()
    }

    /** Call just before Wine is started. */
    fun onWineStarting() {
        if (preparedAt != 0L && wineAt == 0L) wineAt = SystemClock.uptimeMillis()
    }

    /** Call when a game window appears. The first one of a launch ends the measurement and saves it. */
    fun onGameWindowShown(context: Context) {
        val play = playAt
        val prepared = preparedAt
        val wine = wineAt
        // Cleared first, so later windows of the same session are not measured again.
        playAt = 0L
        if (play == 0L || prepared == 0L || wine == 0L) return
        val now = SystemClock.uptimeMillis()
        val record = encode(prepared - play, wine - prepared, now - wine, slowestStep, slowestStepMs)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, record).apply()
    }

    /** The line for the launcher, or null when no launch has been measured yet. */
    fun note(context: Context): String? =
        format(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    internal fun encode(preparingMs: Long, settingUpMs: Long, startingMs: Long, slowestStep: String, slowestStepMs: Long): String =
        listOf(preparingMs, settingUpMs, startingMs, slowestStepMs).joinToString("|") + "|" + slowestStep.replace('|', ' ')

    /**
     * "Last launch: 24.3 s from Play to the game's first window (preparing 1.8 s, setting up
     * 3.0 s, Wine and game starting 19.5 s). Slowest preparing step: components, 1.1 s."
     */
    internal fun format(record: String?): String? {
        val parts = record?.split('|', limit = 5) ?: return null
        if (parts.size != 5) return null
        val times = parts.take(4).map { it.toLongOrNull()?.takeIf { ms -> ms >= 0 } ?: return null }
        val (preparing, settingUp, starting, slowestMs) = times
        fun s(ms: Long) = String.format(Locale.US, "%.1f s", ms / 1000.0)
        val slowest = parts[4].takeIf { it.isNotBlank() && slowestMs >= 500 }
            ?.let { " Slowest preparing step: $it, ${s(slowestMs)}." }.orEmpty()
        return "Last launch: ${s(preparing + settingUp + starting)} from Play to the game's first window " +
            "(preparing ${s(preparing)}, setting up ${s(settingUp)}, Wine and game starting ${s(starting)}).$slowest"
    }
}
