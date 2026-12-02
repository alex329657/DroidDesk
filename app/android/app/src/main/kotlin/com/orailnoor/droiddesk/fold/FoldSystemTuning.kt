package com.orailnoor.droiddesk.fold

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Surface

/** Display-rate and One UI process-survival helpers for the Galaxy Z Fold7 build. */
object FoldSystemTuning {
    private const val TAG = "FoldSystemTuning"
    private const val PREFS = "fold7_display"
    private const val KEY_HIGH_REFRESH = "high_refresh"
    private const val KEY_FORCE_MAX_REFRESH = "force_max_refresh"
    private const val KEY_HINTS_DISMISSED = "survival_hints_dismissed_v1"

    fun isHighRefreshEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_HIGH_REFRESH, true)

    /**
     * Pins the display mode to its fastest rate even while the desktop is idle. Off by default:
     * the Fold7's LTPO panels drop to 1-10 Hz on a static screen, which a pinned mode prevents.
     */
    fun isForceMaxRefreshEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_FORCE_MAX_REFRESH, false)

    @Suppress("DEPRECATION")
    private fun displayOf(activity: Activity): Display? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.display else activity.windowManager.defaultDisplay

    /**
     * Opt-in ([isForceMaxRefreshEnabled]): pin the panel's fastest mode at the current resolution.
     * By default only [applySurfaceFrameRate] votes for 120 Hz, which SurfaceFlinger honours while
     * the X11 surface posts frames and releases when the desktop is idle.
     */
    fun preferHighRefreshRate(activity: Activity) {
        if (!isHighRefreshEnabled(activity) || !isForceMaxRefreshEnabled(activity)) return
        val display = displayOf(activity) ?: return
        val current = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        val attrs = activity.window.attributes
        if (attrs.preferredDisplayModeId != best.modeId) {
            attrs.preferredDisplayModeId = best.modeId
            activity.window.attributes = attrs
            Log.i(TAG, "Preferred display mode ${best.modeId}: ${best.physicalWidth}x${best.physicalHeight}@${best.refreshRate}")
        }
    }

    /** Tells the compositor the X11 surface wants the panel's maximum rate (API 30+). */
    fun applySurfaceFrameRate(activity: Activity, surface: Surface?) {
        if (surface == null || !surface.isValid || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (!isHighRefreshEnabled(activity)) return
        val display = displayOf(activity) ?: return
        val max = display.supportedModes.maxOfOrNull { it.refreshRate } ?: return
        runCatching { surface.setFrameRate(max, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) }
            .onFailure { Log.w(TAG, "setFrameRate failed", it) }
    }

    /**
     * Android 12+ kills "phantom" child processes beyond a small budget; a full XFCE session
     * crosses it quickly. Android 14+ exposes "Disable child process restrictions" in
     * Developer options. Older builds store it as a global setting; Android 14+ (checked on the
     * Fold7, Android 17) stores the feature-flag override as a persistent system property.
     */
    private fun phantomProcessMonitorDisabled(context: Context): Boolean? {
        val value = runCatching {
            Settings.Global.getString(context.contentResolver, PHANTOM_FLAG)
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: runCatching {
            ProcessBuilder("/system/bin/getprop", "persist.sys.fflag.override.$PHANTOM_FLAG")
                .redirectErrorStream(true).start()
                .let { p -> p.inputStream.bufferedReader().readText().trim().also { p.waitFor() } }
        }.getOrNull()?.takeIf { it.isNotBlank() }
        return value?.equals("false", ignoreCase = true)
    }

    private const val PHANTOM_FLAG = "settings_enable_monitor_phantom_procs"

    private fun batteryUnrestricted(context: Context): Boolean {
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return power.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** One-time checklist for keeping the session alive on One UI; skipped once everything is set. */
    fun maybeShowSurvivalHints(activity: Activity) {
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_HINTS_DISMISSED, false)) return
        val phantomOff = phantomProcessMonitorDisabled(activity)
        val batteryOk = batteryUnrestricted(activity)
        if (phantomOff == true && batteryOk) return

        val steps = buildList {
            if (phantomOff != true) {
                add("Settings → Developer options → turn ON \"Disable child process restrictions\". " +
                    "Without it One UI may kill XFCE apps after a few minutes.")
            }
            if (!batteryOk) {
                add("Settings → Apps → DroidDesk → Battery → \"Unrestricted\".")
            }
            add("Settings → Display → \"Apps on cover screen\" → set DroidDesk to \"Always\" " +
                "so the desktop keeps running when you fold the phone.")
        }
        AlertDialog.Builder(activity)
            .setTitle("Keep the Linux desktop alive")
            .setMessage(steps.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n\n"))
            .setPositiveButton("Developer options") { _, _ ->
                runCatching {
                    activity.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                }
            }
            .setNeutralButton("Later", null)
            .setNegativeButton("Don't show again") { _, _ ->
                prefs.edit().putBoolean(KEY_HINTS_DISMISSED, true).apply()
            }
            .show()
    }
}
