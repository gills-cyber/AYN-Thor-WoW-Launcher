package app.gamenative.utils

import android.content.Context
import app.gamenative.data.TouchGestureConfig
import com.winlator.container.Container

/**
 * "Touch screen clicks": a tap on the game screen clicks exactly where the finger is, so a quest
 * button or a bag can be tapped instead of steered to with a stick.
 *
 * Without it the game screen works as a laptop touchpad: a finger moves the pointer from where it
 * is, and a tap clicks wherever the pointer already was, not under the finger.
 *
 * It turns on the touchscreen mode that the game session already has (the same one as the in-game
 * menu's touchscreen switch) and, unless the gestures were changed in the game's own touch settings,
 * gives it gestures that suit WoW:
 * - tap: left click under the finger, sent when the finger lifts
 * - long press: right click (talk to an NPC, loot, open a corpse)
 * - drag: hold the left button (drag an item, turn the camera)
 * - two-finger tap: right click; pinch: zoom (mouse wheel)
 * - no double-tap, so two quick taps on two buttons stay two single clicks
 * - no two-finger drag (it sends arrow keys, which walk and turn the character) and no
 *   three-finger gestures (keyboard, Escape), so a clumsy touch does nothing unexpected
 * - the pointer stays visible, for the sticks, also with gestures kept from the game's settings
 */
object TouchClicks {
    private const val PREFS = "wow_forever"
    private const val KEY_LAST_WRITTEN = "touch_clicks_gestures_written"

    private fun key(flavor: String) = "touch_clicks_$flavor"

    /** On by default. */
    fun isEnabled(context: Context, flavor: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(key(flavor), true)

    fun setEnabled(context: Context, flavor: String, enabled: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(key(flavor), enabled).apply()

    val WOW_GESTURES = TouchGestureConfig(
        tapEnabled = true,
        tapAction = TouchGestureConfig.ACTION_LEFT_CLICK,
        longPressEnabled = true,
        longPressAction = TouchGestureConfig.ACTION_RIGHT_CLICK,
        longPressMouseBehavior = TouchGestureConfig.MOUSE_BEHAVIOR_CLICK,
        longPressDelay = 400,
        doubleTapEnabled = false,
        twoFingerDragEnabled = false,
        threeFingerTapEnabled = false,
        threeFingerDragEnabled = false,
        threeFingerHoldEnabled = false,
        showCursorInTouchscreenMode = true,
    )

    /**
     * Which gestures to store. Ours when there are none, or when the stored ones are the ones this
     * launcher wrote last time (so a later version can improve them). Anything else was set in the
     * game's own touch settings and is kept.
     */
    fun gesturesToStore(current: String, lastWritten: String?): String {
        val ours = WOW_GESTURES.toJson()
        if (current.isBlank() || current == lastWritten) return ours
        // Kept, but with the pointer visible: hidden, the right stick's mouse mode would have no pointer.
        val kept = TouchGestureConfig.fromJson(current)
        return if (kept.showCursorInTouchscreenMode) current else kept.copy(showCursorInTouchscreenMode = true).toJson()
    }

    /** Sets the container's touch mode for the next session. The caller saves the container. */
    fun applyTo(context: Context, container: Container, flavor: String) {
        val on = isEnabled(context, flavor)
        container.setTouchscreenMode(on)
        if (!on) return
        // A tap must reach the game, whatever the in-game menu's "disable mouse" switch was left at.
        container.setDisableMouseInput(false)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val gestures = gesturesToStore(container.getGestureConfig(), prefs.getString(KEY_LAST_WRITTEN, null))
        if (gestures == WOW_GESTURES.toJson()) prefs.edit().putString(KEY_LAST_WRITTEN, gestures).apply()
        container.setGestureConfig(gestures)
    }
}
