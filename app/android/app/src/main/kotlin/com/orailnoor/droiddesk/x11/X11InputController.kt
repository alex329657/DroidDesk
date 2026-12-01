package com.orailnoor.droiddesk.x11

import android.view.MotionEvent
import android.view.View
import com.termux.x11.LorieView
import com.termux.x11.MainActivity
import com.termux.x11.input.InputEventSender
import com.termux.x11.input.TouchInputHandler

/** Connects LorieView to the gesture/input implementation imported from Termux:X11. */
class X11InputController(
    private val lorieView: LorieView,
    onThreeFingerTap: () -> Unit = {},
) {
    private val inputHandler = TouchInputHandler(
        MainActivity.getInstance(),
        InputEventSender(lorieView),
    )

    /** Input mode the user picked last time; survives app restarts. */
    private val savedModes = lorieView.context.getSharedPreferences("desktop_input", android.content.Context.MODE_PRIVATE)

    var mode: Int = savedModes.getInt(KEY_MODE, TouchInputHandler.InputMode.TRACKPAD)
        private set

    init {
        setMode(mode)
        MainActivity.getInstance().setKeyHandler(inputHandler::sendKeyEvent)
        TouchInputHandler.setThreeFingerTapListener { onThreeFingerTap() }
        lorieView.setCallback { width, height, transform ->
            inputHandler.handleInputTransformChanged(width, height, transform)
        }
        lorieView.setOnTouchListener(::handleMotionEvent)
        lorieView.setOnGenericMotionListener(::handleMotionEvent)
    }

    fun nextMode(): Int {
        val next = when (mode) {
            TouchInputHandler.InputMode.TRACKPAD -> TouchInputHandler.InputMode.SIMULATED_TOUCH
            TouchInputHandler.InputMode.SIMULATED_TOUCH -> TouchInputHandler.InputMode.TOUCH
            else -> TouchInputHandler.InputMode.TRACKPAD
        }
        setMode(next)
        return next
    }

    fun modeLabel(): String = when (mode) {
        TouchInputHandler.InputMode.SIMULATED_TOUCH -> "Touchscreen"
        TouchInputHandler.InputMode.TOUCH -> "Direct touch"
        else -> "Trackpad"
    }

    fun dispose() {
        MainActivity.getInstance().setKeyHandler(null)
        TouchInputHandler.setThreeFingerTapListener(null)
        lorieView.setOnTouchListener(null)
        lorieView.setOnGenericMotionListener(null)
        lorieView.setCallback(null)
    }

    /**
     * Temporarily forces an input mode without remembering it (Flex mode turns the lower half
     * of the screen into a trackpad). Pass null to return to the user's own mode.
     */
    fun overrideMode(forced: Int?) {
        applyInputMode(forced ?: mode)
    }

    private fun setMode(newMode: Int) {
        mode = newMode
        savedModes.edit().putInt(KEY_MODE, newMode).apply()
        applyInputMode(newMode)
    }

    private fun applyInputMode(newMode: Int) {
        val prefs = MainActivity.getPrefs()
        prefs.touchMode.put(newMode.toString())
        inputHandler.reloadPreferences(prefs)
    }

    private fun handleMotionEvent(view: View, event: MotionEvent): Boolean =
        inputHandler.handleTouchEvent(lorieView, view, event)

    companion object {
        private const val KEY_MODE = "mode"
        /** Upstream phone default; the Fold7 build picks a per-panel value (FoldDisplayProfile). */
        const val DEFAULT_DISPLAY_SCALE_PERCENT = 150

        /** Scale currently applied to the X server; overlays use it to clear the XFCE dock. */
        @Volatile
        var displayScalePercent: Int = DEFAULT_DISPLAY_SCALE_PERCENT
            private set

        /**
         * Must run before LorieView is measured so the X server starts at the scaled resolution.
         * Calling it again later (fold/unfold, DeX) followed by LorieView.triggerCallback()
         * resizes the running X screen.
         */
        fun configureDisplayScale(percent: Int = DEFAULT_DISPLAY_SCALE_PERCENT) {
            displayScalePercent = percent
            MainActivity.getPrefs().apply {
                displayResolutionMode.put("scaled")
                displayScale.put(percent)
                displayStretch.put(true)
                scaleTouchpad.put(true)
            }
        }
    }
}
