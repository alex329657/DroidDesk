package com.orailnoor.droiddesk.fold

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.view.Display

/**
 * Display profiles for foldables (tuned on Galaxy Z Fold7, works on any device).
 *
 * The Fold7 swaps between two panels that both report Display.DEFAULT_DISPLAY:
 *  - cover screen 6.5", 1080x2520, ~422 ppi, smallestScreenWidthDp ≈ 384..411
 *  - main screen  8.0", 1968x2184, ~368 ppi, smallestScreenWidthDp ≈ 600+
 * and can drive a monitor over USB-C (DisplayPort alt mode) or Samsung DeX.
 *
 * [scalePercent] is the Termux:X11 "scaled" resolution factor (X pixels = view px * 100 / scale);
 * [xftDpi] and [cursorSize] are pushed into XFCE's xsettings at runtime.
 * The main screen uses a smaller scale than the cover so an X pixel has roughly the same
 * physical size on both panels: the inner desktop just gets more room instead of bigger widgets.
 */
enum class FoldDisplayKind { COVER, INNER, EXTERNAL }

data class FoldDisplayProfile(
    val kind: FoldDisplayKind,
    val scalePercent: Int,
    val xftDpi: Int,
    val cursorSize: Int,
) {
    companion object {
        private const val PREFS = "fold7_display"
        /** Wider than any phone cover screen, narrower than any unfolded inner screen. */
        private const val INNER_MIN_SMALLEST_WIDTH_DP = 560

        private val DEFAULTS = mapOf(
            // Cursor 48: at 32 the I-beam over a dark terminal was hard to find on both panels.
            FoldDisplayKind.COVER to FoldDisplayProfile(FoldDisplayKind.COVER, 150, 140, 48),
            FoldDisplayKind.INNER to FoldDisplayProfile(FoldDisplayKind.INNER, 125, 140, 48),
            FoldDisplayKind.EXTERNAL to FoldDisplayProfile(FoldDisplayKind.EXTERNAL, 100, 96, 24),
        )

        fun kindFor(activity: Activity, config: Configuration = activity.resources.configuration): FoldDisplayKind {
            @Suppress("DEPRECATION")
            val display: Display? = activity.windowManager.defaultDisplay
            val onSecondaryDisplay = display != null && display.displayId != Display.DEFAULT_DISPLAY
            if (onSecondaryDisplay || isSamsungDexMode(config)) return FoldDisplayKind.EXTERNAL
            return if (config.smallestScreenWidthDp >= INNER_MIN_SMALLEST_WIDTH_DP) {
                FoldDisplayKind.INNER
            } else {
                FoldDisplayKind.COVER
            }
        }

        fun current(activity: Activity, config: Configuration = activity.resources.configuration): FoldDisplayProfile =
            forKind(activity, kindFor(activity, config))

        /** Built-in defaults, overridden per panel by values stored with [save]. */
        fun forKind(context: Context, kind: FoldDisplayKind): FoldDisplayProfile {
            val base = DEFAULTS.getValue(kind)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val key = kind.name.lowercase()
            return base.copy(
                scalePercent = prefs.getInt("${key}_scale", base.scalePercent).coerceIn(50, 300),
                xftDpi = prefs.getInt("${key}_dpi", base.xftDpi).coerceIn(72, 288),
                cursorSize = prefs.getInt("${key}_cursor", base.cursorSize).coerceIn(16, 96),
            )
        }

        fun save(context: Context, profile: FoldDisplayProfile) {
            val key = profile.kind.name.lowercase()
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("${key}_scale", profile.scalePercent)
                .putInt("${key}_dpi", profile.xftDpi)
                .putInt("${key}_cursor", profile.cursorSize)
                .apply()
        }

        fun reset(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        }

        /**
         * Samsung marks DeX windows with a private uiMode bit (UI_MODE_TYPE_DESK = 2 is also
         * used by DeX on recent One UI). Reflection keeps this compile-safe on non-Samsung SDKs.
         */
        private fun isSamsungDexMode(config: Configuration): Boolean {
            if ((config.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_DESK) return true
            return runCatching {
                val cls = config.javaClass
                val enabled = cls.getField("SEM_DESKTOP_MODE_ENABLED").getInt(null)
                val current = cls.getField("semDesktopModeEnabled").getInt(config)
                current == enabled
            }.getOrDefault(false)
        }
    }
}
