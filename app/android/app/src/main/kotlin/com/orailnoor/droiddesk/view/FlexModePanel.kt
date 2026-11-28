package com.orailnoor.droiddesk.view

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.termux.x11.LorieView
import com.termux.x11.input.InputEventSender
import com.termux.x11.input.InputStub
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Bottom half of the screen in Flex Mode (Galaxy Z Fold half-folded like a laptop):
 * a trackpad, mouse buttons, a keyboard toggle and the extra-keys row, while the
 * Linux desktop is shown on the upper half.
 *
 * Trackpad gestures: one finger moves the pointer, a tap is a left click, a
 * two-finger tap is a right click and a two-finger drag scrolls.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class FlexModePanel(
    context: Context,
    private val lorieView: () -> LorieView?,
    private val onKeyboard: () -> Unit,
) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private var sender: InputEventSender? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.rgb(16, 18, 24))
        val pad = dp(8)
        setPadding(pad, pad, pad, pad)

        addView(ExtraKeysBar(context, lorieView), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val trackpad = TextView(context).apply {
            text = "Trackpad"
            gravity = Gravity.CENTER
            setTextColor(Color.argb(90, 255, 255, 255))
            textSize = 13f
            background = rounded(Color.rgb(30, 34, 44), 18f)
            setOnTouchListener(TrackpadListener())
        }
        addView(trackpad, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(8) })

        val buttons = LinearLayout(context).apply {
            orientation = HORIZONTAL
            addView(panelButton("Left") { click(InputStub.BUTTON_LEFT) }, LayoutParams(0, dp(48), 1f))
            addView(panelButton("⌨") { onKeyboard() }, LayoutParams(dp(64), dp(48)).apply {
                leftMargin = dp(8); rightMargin = dp(8)
            })
            addView(panelButton("Right") { click(InputStub.BUTTON_RIGHT) }, LayoutParams(0, dp(48), 1f))
        }
        addView(buttons, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    private fun input(): InputEventSender? {
        val view = lorieView() ?: return null
        return sender ?: InputEventSender(view).also { sender = it }
    }

    private fun click(button: Int) {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        input()?.sendMouseClick(button, true)
    }

    private fun panelButton(label: String, onClick: () -> Unit) = Button(context).apply {
        text = label
        isAllCaps = false
        setTextColor(Color.WHITE)
        stateListAnimator = null
        background = rounded(Color.rgb(44, 50, 64), 14f)
        setOnClickListener { onClick() }
    }

    private fun rounded(color: Int, radiusDp: Float) = GradientDrawable().apply {
        cornerRadius = radiusDp * density
        setColor(color)
    }

    private fun dp(value: Int) = (value * density).toInt()

    private inner class TrackpadListener : OnTouchListener {
        private val tapSlop = 8 * density
        private val tapTimeoutMs = 250L
        private val pointerSpeed = 1.6f
        private var lastX = 0f
        private var lastY = 0f
        private var downTime = 0L
        private var travelled = 0f
        private var maxPointers = 1

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = event.x; lastY = event.y
                    downTime = event.eventTime
                    travelled = 0f
                    maxPointers = 1
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    maxPointers = maxOf(maxPointers, event.pointerCount)
                    lastX = averageX(event); lastY = averageY(event)
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    // Re-anchor on the fingers that stay down to avoid a jump.
                    lastX = averageX(event, skip = event.actionIndex)
                    lastY = averageY(event, skip = event.actionIndex)
                }
                MotionEvent.ACTION_MOVE -> {
                    val x = averageX(event)
                    val y = averageY(event)
                    val dx = x - lastX
                    val dy = y - lastY
                    lastX = x; lastY = y
                    travelled += hypot(dx, dy)
                    if (event.pointerCount >= 2) {
                        input()?.sendMouseWheelEvent(-dx, -dy)
                    } else if (abs(dx) > 0f || abs(dy) > 0f) {
                        input()?.sendCursorMove(dx * pointerSpeed, dy * pointerSpeed, true)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val quick = event.eventTime - downTime < tapTimeoutMs
                    if (quick && travelled < tapSlop) {
                        click(if (maxPointers >= 2) InputStub.BUTTON_RIGHT else InputStub.BUTTON_LEFT)
                    }
                }
            }
            return true
        }

        private fun averageX(event: MotionEvent, skip: Int = -1): Float {
            var sum = 0f; var n = 0
            for (i in 0 until event.pointerCount) if (i != skip) { sum += event.getX(i); n++ }
            return if (n == 0) event.x else sum / n
        }

        private fun averageY(event: MotionEvent, skip: Int = -1): Float {
            var sum = 0f; var n = 0
            for (i in 0 until event.pointerCount) if (i != skip) { sum += event.getY(i); n++ }
            return if (n == 0) event.y else sum / n
        }
    }

    companion object {
        /** Layout params that place the panel below the hinge, [hingeBottom] px from the top. */
        fun paramsBelowHinge(hingeBottom: Int) = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
            Gravity.TOP,
        ).apply { topMargin = hingeBottom }
    }
}
