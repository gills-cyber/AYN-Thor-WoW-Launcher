package app.gamenative.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LaunchTimingTest {
    @Test
    fun formatsARecord() {
        assertEquals(
            "Last launch: 24.3 s from Play to the game's first window (preparing 1.8 s, setting up 3.0 s, " +
                "Wine and game starting 19.5 s). Slowest preparing step: drivers and components, 1.1 s.",
            LaunchTiming.format(LaunchTiming.encode(1800, 3000, 19500, "drivers and components", 1100)),
        )
    }

    @Test
    fun leavesOutAQuickSlowestStep() {
        assertEquals(
            "Last launch: 3.0 s from Play to the game's first window (preparing 0.2 s, setting up 0.8 s, Wine and game starting 2.0 s).",
            LaunchTiming.format(LaunchTiming.encode(200, 800, 2000, "container setup", 120)),
        )
    }

    @Test
    fun stepNameCannotBreakTheRecord() {
        assertEquals(
            "Last launch: 3.0 s from Play to the game's first window (preparing 1.0 s, setting up 1.0 s, " +
                "Wine and game starting 1.0 s). Slowest preparing step: a b, 0.9 s.",
            LaunchTiming.format(LaunchTiming.encode(1000, 1000, 1000, "a|b", 900)),
        )
    }

    @Test
    fun rejectsDamagedRecords() {
        assertNull(LaunchTiming.format(null))
        assertNull(LaunchTiming.format(""))
        assertNull(LaunchTiming.format("1|2|3"))
        assertNull(LaunchTiming.format("1|x|3|4|step"))
        assertNull(LaunchTiming.format("1|-2|3|4|step"))
    }
}
