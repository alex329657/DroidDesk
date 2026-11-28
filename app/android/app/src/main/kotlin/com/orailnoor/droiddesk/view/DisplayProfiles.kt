package com.orailnoor.droiddesk.view

import android.app.Activity
import android.content.Context
import android.view.Display
import com.termux.x11.utils.SamsungDexUtils

/**
 * Per-screen desktop scaling for foldables (Galaxy Z Fold) and external displays.
 *
 * The X11 framebuffer is the Android surface size divided by the scale, so a higher
 * percentage means bigger UI and fewer Linux pixels. A narrow cover screen needs larger
 * UI than the near-square inner screen, and a monitor or DeX needs none. Each screen
 * keeps its own value, so folding or unfolding switches scale automatically.
 */
object DisplayProfiles {
    enum class Screen(val label: String, val defaultScale: Int) {
        COVER("Cover screen", 150),
        MAIN("Main screen", 125),
        EXTERNAL("External display", 100),
    }

    val SCALE_STEPS = listOf(100, 125, 150, 175, 200)

    /** Below this smallest width (dp) a display is treated as a phone/cover screen. */
    private const val LARGE_SCREEN_MIN_DP = 600
    private const val PREFS = "display_profiles"

    @Suppress("DEPRECATION")
    fun current(activity: Activity): Screen {
        val display = activity.windowManager.defaultDisplay
        if (display != null && display.displayId != Display.DEFAULT_DISPLAY) return Screen.EXTERNAL
        if (runCatching { SamsungDexUtils.checkDeXEnabled(activity) }.getOrDefault(false)) {
            return Screen.EXTERNAL
        }
        // Use the physical display size rather than the window size, so split-screen
        // on the inner screen does not flip to the cover-screen profile.
        val metrics = android.util.DisplayMetrics()
        display?.getRealMetrics(metrics)
        val density = metrics.density.takeIf { it > 0f } ?: activity.resources.displayMetrics.density
        val smallestDp = if (metrics.widthPixels > 0) {
            minOf(metrics.widthPixels, metrics.heightPixels) / density
        } else {
            activity.resources.configuration.smallestScreenWidthDp.toFloat()
        }
        return if (smallestDp >= LARGE_SCREEN_MIN_DP) Screen.MAIN else Screen.COVER
    }

    fun scaleFor(context: Context, screen: Screen): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(screen.name, screen.defaultScale)
            .takeIf { it in SCALE_STEPS } ?: screen.defaultScale

    /** Moves to the next scale step for [screen], wrapping around, and returns it. */
    fun cycleScale(context: Context, screen: Screen): Int {
        val now = scaleFor(context, screen)
        val next = SCALE_STEPS[(SCALE_STEPS.indexOf(now) + 1) % SCALE_STEPS.size]
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(screen.name, next).apply()
        return next
    }
}
