package app.gamenative.externaldisplay

import android.content.Context
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import app.gamenative.R
import com.winlator.xserver.XKeycode
import com.winlator.xserver.XServer

class ExternalOnScreenKeyboardView(
    context: Context,
    private val xServer: XServer,
    private val theme: PadTheme = PadTheme.DEFAULT,
) : LinearLayout(context) {

    private enum class ShiftState { OFF, ON, CTRL, ALT, CAPS }

    private data class KeySpec(
        val normalLabel: String,
        val shiftedLabel: String? = null,
        val keycode: XKeycode? = null,
        val weight: Float = 1f,
        val isLetter: Boolean = false,
        val action: Action = Action.INPUT,
        /** Symbol-page keys that type the shifted character (e.g. "!" is Shift+1). */
        val sendShifted: Boolean = false,
    )

    private enum class Action { INPUT, SHIFT, BACKSPACE, ENTER, SPACE, ARROW_LEFT, ARROW_DOWN, ARROW_RIGHT, ARROW_UP, SYMBOLS }

    private data class KeyButton(
        val spec: KeySpec,
        val button: Button,
    )

    /**
     * Text-entry mode: keys go to these callbacks instead of the game. Used to type a name for a pad
     * button. Enter finishes the entry.
     */
    class Capture(val onText: (String) -> Unit, val onBackspace: () -> Unit, val onEnter: () -> Unit)

    var capture: Capture? = null

    /** Called after the Enter key has been released (not while typing a button name). */
    var onEnterReleased: (() -> Unit)? = null

    private val keyButtons = mutableListOf<KeyButton>()
    private val downKeys = mutableSetOf<XKeycode>()
    private var shiftState: ShiftState = ShiftState.OFF
    private var showSymbols = false

    // These must be declared before init: building the layout uses them.
    // Gboard-style pop-up above a pressed character key. Not for Shift, Space, Backspace or the symbols key.
    private val previews = mutableMapOf<KeySpec, PopupWindow>()
    private val previewHides = mutableMapOf<KeySpec, Runnable>()
    private val repeatHandler = android.os.Handler(android.os.Looper.getMainLooper())
    /** Reusable pop-up windows. Two are enough for typing with both thumbs at once; a third key in flight reuses the oldest. */
    private val previewPool = ArrayList<Preview>(MAX_PREVIEWS)

    /** Takes the pop-up windows down after a while without typing, so no idle window is left on screen. */
    private val releasePreviews: Runnable = object : Runnable {
        override fun run() {
            // A key still held keeps its pop-up; look again later.
            if (previews.isEmpty()) hideAllPreviews() else repeatHandler.postDelayed(this, PREVIEW_KEEP_MS)
        }
    }

    private val repeatTasks = mutableMapOf<XKeycode, Runnable>()
    private val pressedAt = mutableMapOf<XKeycode, Long>()
    private var lastShiftTapAt = 0L
    private var shiftBeforeTap = ShiftState.OFF
    private var built = false

    init {
        orientation = VERTICAL
        setMotionEventSplittingEnabled(true)
        val padding = dp(8)
        setPadding(padding, padding, padding, padding)
        setBackgroundColor(theme.background)
        buildLayout()
        refreshLabels()
        built = true
    }

    private fun buildLayout() {
        hideAllPreviews()
        keyButtons.clear()
        removeAllViews()
        if (showSymbols) buildSymbolsPage() else buildMainPage()
    }

    /** Letters, digits and the few symbols used when chatting. Everything else lives on the symbols page. */
    private fun buildMainPage() {
        // Laid out like Gboard: number row, then QWERTY with the home row nudged in, no Esc or Tab.
        addRow(
            listOf(
                KeySpec("1", "!", XKeycode.KEY_1),
                KeySpec("2", "@", XKeycode.KEY_2),
                KeySpec("3", "#", XKeycode.KEY_3),
                KeySpec("4", "$", XKeycode.KEY_4),
                KeySpec("5", "%", XKeycode.KEY_5),
                KeySpec("6", "^", XKeycode.KEY_6),
                KeySpec("7", "&", XKeycode.KEY_7),
                KeySpec("8", "*", XKeycode.KEY_8),
                KeySpec("9", "(", XKeycode.KEY_9),
                KeySpec("0", ")", XKeycode.KEY_0),
            ),
        )

        addRow(
            listOf(
                KeySpec("q", "Q", XKeycode.KEY_Q, isLetter = true),
                KeySpec("w", "W", XKeycode.KEY_W, isLetter = true),
                KeySpec("e", "E", XKeycode.KEY_E, isLetter = true),
                KeySpec("r", "R", XKeycode.KEY_R, isLetter = true),
                KeySpec("t", "T", XKeycode.KEY_T, isLetter = true),
                KeySpec("y", "Y", XKeycode.KEY_Y, isLetter = true),
                KeySpec("u", "U", XKeycode.KEY_U, isLetter = true),
                KeySpec("i", "I", XKeycode.KEY_I, isLetter = true),
                KeySpec("o", "O", XKeycode.KEY_O, isLetter = true),
                KeySpec("p", "P", XKeycode.KEY_P, isLetter = true),
            ),
        )

        addRow(
            listOf(
                KeySpec("a", "A", XKeycode.KEY_A, isLetter = true),
                KeySpec("s", "S", XKeycode.KEY_S, isLetter = true),
                KeySpec("d", "D", XKeycode.KEY_D, isLetter = true),
                KeySpec("f", "F", XKeycode.KEY_F, isLetter = true),
                KeySpec("g", "G", XKeycode.KEY_G, isLetter = true),
                KeySpec("h", "H", XKeycode.KEY_H, isLetter = true),
                KeySpec("j", "J", XKeycode.KEY_J, isLetter = true),
                KeySpec("k", "K", XKeycode.KEY_K, isLetter = true),
                KeySpec("l", "L", XKeycode.KEY_L, isLetter = true),
            ),
            indent = 0.5f,
        )

        addRow(
            listOf(
                KeySpec("Shift", weight = 1.5f, action = Action.SHIFT),
                KeySpec("z", "Z", XKeycode.KEY_Z, isLetter = true),
                KeySpec("x", "X", XKeycode.KEY_X, isLetter = true),
                KeySpec("c", "C", XKeycode.KEY_C, isLetter = true),
                KeySpec("v", "V", XKeycode.KEY_V, isLetter = true),
                KeySpec("b", "B", XKeycode.KEY_B, isLetter = true),
                KeySpec("n", "N", XKeycode.KEY_N, isLetter = true),
                KeySpec("m", "M", XKeycode.KEY_M, isLetter = true),
                KeySpec("⌫", keycode = XKeycode.KEY_BKSP, weight = 1.5f, action = Action.BACKSPACE),
            ),
        )

        addRow(
            listOf(
                KeySpec("?123", weight = 1.5f, action = Action.SYMBOLS),
                KeySpec(",", "<", XKeycode.KEY_COMMA),
                KeySpec("/", "?", XKeycode.KEY_SLASH),
                KeySpec("Space", keycode = XKeycode.KEY_SPACE, weight = 4f, action = Action.SPACE),
                KeySpec(".", ">", XKeycode.KEY_PERIOD),
                KeySpec("Enter", keycode = XKeycode.KEY_ENTER, weight = 1.5f, action = Action.ENTER),
            ),
        )
    }

    /** Every symbol key, each typing the character it shows. "ABC" returns to the letters. */
    private fun buildSymbolsPage() {
        fun sym(label: String, key: XKeycode, shifted: Boolean) = KeySpec(label, keycode = key, sendShifted = shifted)

        addRow(
            listOf(
                sym("!", XKeycode.KEY_1, true),
                sym("@", XKeycode.KEY_2, true),
                sym("#", XKeycode.KEY_3, true),
                sym("$", XKeycode.KEY_4, true),
                sym("%", XKeycode.KEY_5, true),
                sym("^", XKeycode.KEY_6, true),
                sym("&", XKeycode.KEY_7, true),
                sym("*", XKeycode.KEY_8, true),
                sym("(", XKeycode.KEY_9, true),
                sym(")", XKeycode.KEY_0, true),
                KeySpec("⌫", keycode = XKeycode.KEY_BKSP, weight = 1.75f, action = Action.BACKSPACE),
            ),
        )

        addRow(
            listOf(
                sym("-", XKeycode.KEY_MINUS, false),
                sym("_", XKeycode.KEY_MINUS, true),
                sym("=", XKeycode.KEY_EQUAL, false),
                sym("+", XKeycode.KEY_EQUAL, true),
                sym("[", XKeycode.KEY_BRACKET_LEFT, false),
                sym("]", XKeycode.KEY_BRACKET_RIGHT, false),
                sym("{", XKeycode.KEY_BRACKET_LEFT, true),
                sym("}", XKeycode.KEY_BRACKET_RIGHT, true),
                sym("\\", XKeycode.KEY_BACKSLASH, false),
                sym("|", XKeycode.KEY_BACKSLASH, true),
            ),
        )

        addRow(
            listOf(
                sym(";", XKeycode.KEY_SEMICOLON, false),
                sym(":", XKeycode.KEY_SEMICOLON, true),
                sym("'", XKeycode.KEY_APOSTROPHE, false),
                sym("\"", XKeycode.KEY_APOSTROPHE, true),
                sym("`", XKeycode.KEY_GRAVE, false),
                sym("~", XKeycode.KEY_GRAVE, true),
                sym("<", XKeycode.KEY_COMMA, true),
                sym(">", XKeycode.KEY_PERIOD, true),
                sym("/", XKeycode.KEY_SLASH, false),
                sym("?", XKeycode.KEY_SLASH, true),
                KeySpec("Enter", keycode = XKeycode.KEY_ENTER, weight = 1.75f, action = Action.ENTER),
            ),
        )

        addRow(
            listOf(
                KeySpec("ABC", weight = 1.5f, action = Action.SYMBOLS),
                KeySpec("Space", keycode = XKeycode.KEY_SPACE, weight = 6f, action = Action.SPACE),
                KeySpec("←", keycode = XKeycode.KEY_LEFT, weight = 1.25f, action = Action.ARROW_LEFT),
                KeySpec("↓", keycode = XKeycode.KEY_DOWN, weight = 1.25f, action = Action.ARROW_DOWN),
                KeySpec("↑", keycode = XKeycode.KEY_UP, weight = 1.25f, action = Action.ARROW_UP),
                KeySpec("→", keycode = XKeycode.KEY_RIGHT, weight = 1.25f, action = Action.ARROW_RIGHT),
            ),
        )
    }

    private fun addRow(keys: List<KeySpec>, indent: Float = 0f) {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

        val margin = dp(3)
        val height = dp(56 * PadSettings.int(PadSettings.KB_HEIGHT) / 100)

        fun gap() = row.addView(View(context), LayoutParams(0, height, indent))
        if (indent > 0f) gap()
        keys.forEach { spec ->
            val button = Button(context).apply {
                isAllCaps = false
                setTextColor(theme.text)
                setTextSize(16f)
                typeface = theme.typeface
                text = spec.normalLabel
                background = createKeyBackground(normal = true)
                tag = FACE_NORMAL
                setPadding(0, 0, 0, 0)
                layoutParams = LayoutParams(0, height, spec.weight).apply {
                    setMargins(margin, margin, margin, margin)
                }
                setOnTouchListener { view, event ->
                    handleKeyTouch(spec, event, this)
                    // The key has already gone to the game. The vibration is a call into the system that
                    // can take several milliseconds on a busy device, so it comes after, never before.
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    false
                }
            }
            keyButtons += KeyButton(spec, button)
            row.addView(button)
        }
        if (indent > 0f) gap()

        addView(row)
    }

    private fun handleKeyTouch(spec: KeySpec, event: MotionEvent, button: Button) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Send the key first: the pop-up is only decoration and must never hold the key back.
                // Its label is read before, because a one-shot Shift is let go (and the labels change) on the key.
                val label = button.text?.toString().orEmpty()
                onKeyDown(spec)
                if (spec.action == Action.INPUT && PadSettings.bool(PadSettings.KB_POPUP)) showPreview(spec, button, label)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                hidePreview(spec)
                onKeyUp(spec, cancel = event.actionMasked == MotionEvent.ACTION_CANCEL)
            }
        }
    }


    /**
     * A pop-up window kept for reuse. Adding and removing a window on every tap costs calls into the
     * window manager (and a new surface) each time, which slowed typing down; a kept window is only
     * moved, filled and shown or hidden.
     */
    private class Preview(val popup: PopupWindow, val text: TextView) {
        var spec: KeySpec? = null
    }

    private fun showPreview(spec: KeySpec, button: Button, label: String) {
        try {
            if (label.isEmpty()) return
            if (!button.isAttachedToWindow) return
            val density = resources.displayMetrics.density
            val w = (button.width + 12 * density).toInt()
            val h = (button.height + 4 * density).toInt()
            val loc = IntArray(2)
            button.getLocationOnScreen(loc)
            val x = loc[0] - (w - button.width) / 2
            val y = loc[1] - h - (4 * density).toInt()

            val preview = previewFor(spec)
            preview.spec = spec
            previewHides.remove(spec)?.let { repeatHandler.removeCallbacks(it) }
            preview.text.text = label
            preview.text.visibility = View.VISIBLE
            if (preview.popup.isShowing) {
                preview.popup.update(x, y, w, h)
            } else {
                preview.popup.width = w
                preview.popup.height = h
                preview.popup.showAtLocation(button, Gravity.NO_GRAVITY, x, y)
            }
            previews[spec] = preview.popup
            repeatHandler.removeCallbacks(releasePreviews)
            repeatHandler.postDelayed(releasePreviews, PREVIEW_KEEP_MS)
        } catch (_: Throwable) {
            // A missing preview must never stop the key from typing.
        }
    }

    /** The window already showing this key, else a free one, else a new one, else the oldest. */
    private fun previewFor(spec: KeySpec): Preview {
        previewPool.firstOrNull { it.spec == spec }?.let { return it }
        previewPool.firstOrNull { it.spec == null }?.let { return it }
        if (previewPool.size < MAX_PREVIEWS) {
            val density = resources.displayMetrics.density
            val text = TextView(context).apply {
                gravity = Gravity.CENTER
                setTextColor(theme.text)
                setTextSize(26f)
                typeface = theme.typeface
                background = theme.buttonBackground(density, 10f, active = true)
            }
            val popup = PopupWindow(text, 1, 1, false).apply {
                isTouchable = false
                isClippingEnabled = false
                // No window animation: the pop-up should be there the moment the key is.
                animationStyle = 0
            }
            return Preview(popup, text).also { previewPool += it }
        }
        // Every window is busy (fast typing with both thumbs): take one whose key was already let go,
        // else the oldest, so a key still under a finger keeps its pop-up where possible.
        val index = previewPool.indexOfFirst { p -> p.spec?.let { it in previewHides } == true }.takeIf { it >= 0 } ?: 0
        val oldest = previewPool.removeAt(index)
        oldest.spec?.let { old ->
            previewHides.remove(old)?.let { repeatHandler.removeCallbacks(it) }
            previews.remove(old)
        }
        oldest.spec = null
        previewPool += oldest
        return oldest
    }

    /** Lets go of the pop-up after a short hold, so a quick tap is still readable. */
    private fun hidePreview(spec: KeySpec) {
        if (previews[spec] == null) return
        val hold = PadSettings.int(PadSettings.KB_POPUP_MS).toLong()
        val hide = Runnable {
            previewHides.remove(spec)
            previews.remove(spec)
            previewPool.firstOrNull { it.spec == spec }?.let {
                it.spec = null
                // Hidden, not dismissed: the window stays for the next key (see [releasePreviews]).
                it.text.visibility = View.INVISIBLE
            }
        }
        previewHides.remove(spec)?.let { repeatHandler.removeCallbacks(it) }
        if (hold <= 0L) hide.run() else {
            previewHides[spec] = hide
            repeatHandler.postDelayed(hide, hold)
        }
    }

    private fun hideAllPreviews() {
        repeatHandler.removeCallbacks(releasePreviews)
        previewHides.values.forEach { repeatHandler.removeCallbacks(it) }
        previewHides.clear()
        previews.clear()
        previewPool.forEach { try { it.popup.dismiss() } catch (_: Throwable) {} }
        previewPool.clear()
    }

    private fun onKeyDown(spec: KeySpec) {
        capture?.let { cap ->
            when (spec.action) {
                Action.SHIFT, Action.SYMBOLS -> Unit
                Action.BACKSPACE -> cap.onBackspace()
                Action.ENTER -> cap.onEnter()
                Action.SPACE -> cap.onText(" ")
                Action.INPUT -> {
                    val useShift = spec.sendShifted || when (shiftState) {
                        ShiftState.OFF, ShiftState.CTRL, ShiftState.ALT -> false
                        ShiftState.ON -> true
                        ShiftState.CAPS -> spec.isLetter
                    }
                    // Symbol-page keys already show the character they type.
                    val text = if (useShift && !spec.sendShifted) spec.shiftedLabel ?: spec.normalLabel else spec.normalLabel
                    cap.onText(text)
                    consumeOneShot()
                }
                else -> Unit
            }
            return
        }
        when (spec.action) {
            Action.SHIFT, Action.SYMBOLS -> Unit
            Action.BACKSPACE -> pressRepeating(XKeycode.KEY_BKSP, heldMods())
            Action.ENTER -> pressKey(XKeycode.KEY_ENTER, heldMods())
            Action.SPACE -> pressKey(XKeycode.KEY_SPACE, heldMods())
            Action.ARROW_LEFT -> pressRepeating(XKeycode.KEY_LEFT, arrowMods())
            Action.ARROW_DOWN -> pressRepeating(XKeycode.KEY_DOWN, arrowMods())
            Action.ARROW_RIGHT -> pressRepeating(XKeycode.KEY_RIGHT, arrowMods())
            Action.ARROW_UP -> pressRepeating(XKeycode.KEY_UP, arrowMods())
            Action.INPUT -> {
                val keycode = spec.keycode ?: return
                val useShift = spec.sendShifted || when (shiftState) {
                    ShiftState.OFF, ShiftState.CTRL, ShiftState.ALT -> false
                    ShiftState.ON -> true
                    ShiftState.CAPS -> spec.isLetter
                }
                val mods = heldMods(useShift)
                pressKey(keycode, mods)
            }
        }
        if (spec.action != Action.SHIFT && spec.action != Action.SYMBOLS) consumeOneShot()
    }

    /** Modifier keys to hold around the next key: Ctrl or Alt when chosen on the Shift key, plus Shift when asked. */
    private fun heldMods(shift: Boolean = shiftState == ShiftState.ON): List<XKeycode> = buildList {
        if (shift) add(XKeycode.KEY_SHIFT_L)
        if (shiftState == ShiftState.CTRL) add(XKeycode.KEY_CTRL_L)
        if (shiftState == ShiftState.ALT) add(XKeycode.KEY_ALT_L)
    }

    /** The on-screen arrows always carry Alt: the WoW chat box only moves its cursor / history on Alt+arrow. */
    private fun arrowMods(): List<XKeycode> = (heldMods() + XKeycode.KEY_ALT_L).distinct()

    /** Shift, Ctrl and Alt apply to one key press only; Caps stays on. */
    private fun consumeOneShot() {
        if (shiftState == ShiftState.ON || shiftState == ShiftState.CTRL || shiftState == ShiftState.ALT) {
            shiftState = ShiftState.OFF
            refreshLabels()
        }
    }

    private fun onKeyUp(spec: KeySpec, cancel: Boolean) {
        if (capture != null && spec.action != Action.SHIFT && spec.action != Action.SYMBOLS) return
        when (spec.action) {
            Action.SHIFT -> if (!cancel) cycleShift()
            Action.SYMBOLS -> if (!cancel) post {
                showSymbols = !showSymbols
                buildLayout()
                refreshLabels()
            }
            Action.BACKSPACE -> releaseRepeating(XKeycode.KEY_BKSP)
            Action.ENTER -> { releaseKey(XKeycode.KEY_ENTER); if (!cancel) onEnterReleased?.invoke() }
            Action.SPACE -> releaseKey(XKeycode.KEY_SPACE)
            Action.ARROW_LEFT -> releaseRepeating(XKeycode.KEY_LEFT)
            Action.ARROW_DOWN -> releaseRepeating(XKeycode.KEY_DOWN)
            Action.ARROW_RIGHT -> releaseRepeating(XKeycode.KEY_RIGHT)
            Action.ARROW_UP -> releaseRepeating(XKeycode.KEY_UP)
            Action.INPUT -> spec.keycode?.let { releaseKey(it) }
        }
    }


    /** One tap steps Shift, Ctrl, Alt, off. A quick second tap turns Caps on (or off, if it was on). */
    private fun cycleShift() {
        val now = android.os.SystemClock.uptimeMillis()
        if (lastShiftTapAt != 0L && now - lastShiftTapAt < PadSettings.int(PadSettings.KB_CAPS_MS)) {
            shiftState = if (shiftBeforeTap == ShiftState.CAPS) ShiftState.OFF else ShiftState.CAPS
            lastShiftTapAt = 0L
        } else {
            shiftBeforeTap = shiftState
            lastShiftTapAt = now
            shiftState = when (shiftState) {
                ShiftState.OFF -> ShiftState.ON
                ShiftState.ON -> ShiftState.CTRL
                ShiftState.CTRL -> ShiftState.ALT
                ShiftState.ALT, ShiftState.CAPS -> ShiftState.OFF
            }
        }
        refreshLabels()
    }

    private fun refreshLabels() {
        val shiftForLetters = shiftState == ShiftState.ON || shiftState == ShiftState.CAPS
        keyButtons.forEach { (spec, button) ->
            if (spec.action == Action.SHIFT) {
                val label = when (shiftState) {
                    ShiftState.OFF -> "Shift"
                    ShiftState.ON -> "Shift"
                    ShiftState.CTRL -> "Ctrl"
                    ShiftState.ALT -> "Alt"
                    ShiftState.CAPS -> "Caps"
                }
                setLabel(button, label)
                when (shiftState) {
                    ShiftState.OFF -> setFace(button, FACE_NORMAL)
                    ShiftState.ON, ShiftState.CTRL, ShiftState.ALT -> setFace(button, FACE_HIGHLIGHT)
                    ShiftState.CAPS -> setFace(button, FACE_STRONG)
                }
                return@forEach
            }

            val showShifted = when {
                spec.isLetter -> shiftForLetters
                shiftState == ShiftState.ON -> true
                else -> false
            }

            setLabel(button, if (showShifted && spec.shiftedLabel != null) spec.shiftedLabel else spec.normalLabel)
            setFace(button, FACE_NORMAL)
        }
    }

    // Changing the Shift state used to give all ~40 keys new text and new drawables, which re-laid out
    // the whole keyboard right after the key was typed. Only keys whose label or face changes are touched.

    private fun setLabel(button: Button, label: String) {
        if (button.text?.toString() != label) button.text = label
    }

    private fun setFace(button: Button, face: Int) {
        if (button.tag == face) return
        button.tag = face
        button.background = when (face) {
            FACE_HIGHLIGHT -> createKeyBackground(highlight = true)
            FACE_STRONG -> createKeyBackground(highlight = true, strong = true)
            else -> createKeyBackground(normal = true)
        }
    }

    // Backspace and the arrows: a tap lasts at least MIN_HOLD_MS (so the game sees it), and holding repeats.

    private fun pressRepeating(key: XKeycode, mods: List<XKeycode> = emptyList()) {
        repeatTasks.remove(key)?.let { repeatHandler.removeCallbacks(it) }
        pressedAt[key] = android.os.SystemClock.uptimeMillis()
        pressKey(key, mods)
        val task = object : Runnable {
            override fun run() {
                releaseKey(key)
                pressKey(key, mods)
                pressedAt[key] = android.os.SystemClock.uptimeMillis()
                repeatHandler.postDelayed(this, 55L)
            }
        }
        repeatTasks[key] = task
        repeatHandler.postDelayed(task, 400L)
    }

    private fun releaseRepeating(key: XKeycode) {
        repeatTasks.remove(key)?.let { repeatHandler.removeCallbacks(it) }
        val held = android.os.SystemClock.uptimeMillis() - (pressedAt.remove(key) ?: 0L)
        val wait = (40L - held).coerceAtLeast(0L)
        if (wait == 0L) releaseKey(key) else repeatHandler.postDelayed({ releaseKey(key) }, wait)
    }

    private fun pressKey(key: XKeycode, mods: List<XKeycode> = emptyList()) {
        if (!downKeys.add(key)) return
        // Shift is skipped if it is already held, so it is not released out from under something else.
        val toHold = mods.filter { it != XKeycode.KEY_SHIFT_L || !xServer.keyboard.modifiersMask.isSet(1) }
        toHold.forEach { xServer.injectKeyPress(it) }
        xServer.injectKeyPress(key)
        toHold.reversed().forEach { xServer.injectKeyRelease(it) }
    }

    private fun releaseKey(key: XKeycode) {
        if (!downKeys.remove(key)) return
        xServer.injectKeyRelease(key)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /** Picks up keyboard setting changes (height) each time the keyboard is shown. */
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (changedView === this && visibility == VISIBLE && built) {
            buildLayout()
            refreshLabels()
        } else if (visibility != VISIBLE && built) {
            hideAllPreviews()
        }
    }

    override fun onDetachedFromWindow() {
        hideAllPreviews()
        repeatTasks.values.forEach { repeatHandler.removeCallbacks(it) }
        repeatTasks.clear()
        downKeys.toList().forEach { key ->
            xServer.injectKeyRelease(key)
        }
        downKeys.clear()
        super.onDetachedFromWindow()
    }

    /** Normal keys use the pad's stone face; Shift/Caps use the glowing face, Caps with the bright outline. */
    private fun createKeyBackground(
        normal: Boolean = false,
        highlight: Boolean = false,
        strong: Boolean = false,
    ): StateListDrawable {
        val density = resources.displayMetrics.density
        val edge = PadSettings.int(PadSettings.KB_BORDER) / 100f
        val face = if (highlight) theme.buttonBackground(density, 8f, active = true, emphasized = strong, edgeLevel = edge)
        else theme.buttonBackground(density, 8f, active = false, edgeLevel = edge)
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), theme.buttonBackground(density, 8f, active = true))
            addState(intArrayOf(), face)
        }
    }

    private companion object {
        const val MAX_PREVIEWS = 2
        const val FACE_NORMAL = 0
        const val FACE_HIGHLIGHT = 1
        const val FACE_STRONG = 2

        /** How long the pop-up windows are kept after the last key, ready for the next one. */
        const val PREVIEW_KEEP_MS = 3000L
    }
}
