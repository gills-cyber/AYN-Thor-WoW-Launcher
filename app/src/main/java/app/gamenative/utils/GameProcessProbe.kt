package app.gamenative.utils

import java.io.File
import java.util.Locale

/**
 * Tells whether the game's own process is still running, by reading /proc.
 *
 * Used when the game's window has closed: once the game's process is gone it has finished saving,
 * and the session can be ended without waiting for the helper programs it started or for Wine's
 * desktop to wind down by itself.
 */
object GameProcessProbe {
    /** "G:\_forever_\Wow.exe" or "Wow.exe" gives "wow". */
    fun normalize(name: String): String {
        val base = name.trim().trim('"').substringAfterLast('/').substringAfterLast('\\').lowercase(Locale.ROOT)
        return base.removeSuffix(".exe")
    }

    /**
     * True when a process with this command line is the game itself ([target] is its normalized name).
     * Wine shows a Windows process with its Windows command line, program first. The desktop host
     * ("explorer /desktop=... game.exe") names the game too, but only as something to start.
     */
    fun isGameCommandLine(args: List<String>, target: String): Boolean {
        if (target.isEmpty() || args.isEmpty()) return false
        if (args.any { it.contains("/desktop", ignoreCase = true) }) return false
        val program = args.firstOrNull { it.contains(".exe", ignoreCase = true) } ?: return false
        val end = program.lowercase(Locale.ROOT).indexOf(".exe") + 4
        return normalize(program.substring(0, end)) == target
    }

    /** The pids of the running game processes, or null when /proc could not be read (unknown, not "none"). */
    fun gamePids(target: String): Set<Int>? {
        val dirs = runCatching {
            File("/proc").listFiles { f -> f.isDirectory && f.name.isNotEmpty() && f.name.all(Char::isDigit) }
        }.getOrNull() ?: return null
        // This app's own process is always listed; without it the listing cannot be trusted.
        if (dirs.none { it.name == android.os.Process.myPid().toString() }) return null
        val pids = HashSet<Int>()
        for (dir in dirs) {
            val bytes = runCatching { File(dir, "cmdline").readBytes() }.getOrNull() ?: continue
            if (bytes.isEmpty()) continue
            val args = String(bytes).split('\u0000').map { it.trim() }.filter { it.isNotEmpty() }
            if (isGameCommandLine(args, target)) dir.name.toIntOrNull()?.let { pids += it }
        }
        return pids
    }

    /**
     * True while the process [pid] still exists in any form that could write: its entry in /proc is
     * there and it is not a finished process waiting to be collected. A process whose main thread has
     * ended but whose other threads still run counts as alive.
     */
    fun isAlive(pid: Int): Boolean {
        val stat = runCatching { File("/proc/$pid/stat").readText() }.getOrNull() ?: return false
        return isAliveStat(stat)
    }

    /** [stat] is the text of /proc/<pid>/stat: "pid (name) state ppid ... num_threads ...". */
    fun isAliveStat(stat: String): Boolean {
        // The name can contain spaces and brackets, so count fields from the last ")".
        val fields = stat.substringAfterLast(')', "").trim().split(' ')
        val state = fields.getOrNull(0)?.takeIf { it.isNotEmpty() } ?: return false
        if (state != "Z" && state != "X") return true
        // Field 20 of the file is the thread count: index 17 after the name.
        return (fields.getOrNull(17)?.toIntOrNull() ?: 1) > 1
    }

    /**
     * Decides from successive snapshots when the game has ended: it must have been seen running first
     * (which proves it can be recognized at all), and then be absent [missesNeeded] times in a row.
     */
    class ExitDetector(private val missesNeeded: Int = 2, seenBefore: Boolean = false) {
        var seen = seenBefore
            private set
        private var misses = 0

        /** [gamePids] as returned by [GameProcessProbe.gamePids]. Returns true once the game has ended. */
        fun onSnapshot(gamePids: Set<Int>?): Boolean {
            if (gamePids == null) return false
            if (gamePids.isNotEmpty()) {
                seen = true
                misses = 0
                return false
            }
            if (!seen) return false
            misses++
            return misses >= missesNeeded
        }
    }
}
