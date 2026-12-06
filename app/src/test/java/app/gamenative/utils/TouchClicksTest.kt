package app.gamenative.utils

import app.gamenative.data.TouchGestureConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchClicksTest {
    private val ours = TouchClicks.WOW_GESTURES.toJson()

    @Test
    fun gesturesSurviveTheRoundTrip() {
        val read = TouchGestureConfig.fromJson(ours)
        assertEquals(TouchClicks.WOW_GESTURES, read)
        assertEquals(TouchGestureConfig.ACTION_LEFT_CLICK, read.tapAction)
        assertTrue(read.longPressEnabled)
        assertEquals(TouchGestureConfig.ACTION_RIGHT_CLICK, read.longPressAction)
        assertEquals(TouchGestureConfig.MOUSE_BEHAVIOR_CLICK, read.longPressMouseBehavior)
        assertFalse(read.doubleTapEnabled)
        assertFalse(read.twoFingerDragEnabled)
        assertFalse(read.threeFingerTapEnabled)
        assertFalse(read.threeFingerHoldEnabled)
        assertTrue(read.showCursorInTouchscreenMode)
    }

    @Test
    fun noGesturesYetGetsOurs() {
        assertEquals(ours, TouchClicks.gesturesToStore("", null))
        assertEquals(ours, TouchClicks.gesturesToStore("  ", "x"))
    }

    @Test
    fun ourOwnEarlierGesturesAreUpdated() {
        val older = TouchGestureConfig(longPressEnabled = true).toJson()
        assertEquals(ours, TouchClicks.gesturesToStore(older, older))
    }

    @Test
    fun gesturesChangedInTheGameAreKept() {
        val custom = TouchGestureConfig(doubleTapEnabled = true, longPressDelay = 800, showCursorInTouchscreenMode = true).toJson()
        assertEquals(custom, TouchClicks.gesturesToStore(custom, ours))
        assertEquals(custom, TouchClicks.gesturesToStore(custom, null))
    }

    @Test
    fun keptGesturesGetAVisiblePointer() {
        val custom = TouchGestureConfig(doubleTapEnabled = true, longPressDelay = 800).toJson()
        val stored = TouchGestureConfig.fromJson(TouchClicks.gesturesToStore(custom, ours))
        assertEquals(TouchGestureConfig.fromJson(custom).copy(showCursorInTouchscreenMode = true), stored)
    }
}
