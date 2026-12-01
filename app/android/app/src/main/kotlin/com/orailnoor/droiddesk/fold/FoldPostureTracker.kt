package com.orailnoor.droiddesk.fold

import android.app.Activity
import android.graphics.Rect
import android.util.Log
import androidx.core.util.Consumer
import androidx.window.java.layout.WindowInfoTrackerCallbackAdapter
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo

/**
 * Reports the hinge posture of a foldable through Jetpack WindowManager.
 *
 * [onTabletop] receives the hinge bounds (window coordinates) while the device is half-open
 * with a horizontal hinge ("Flex mode" on Galaxy Z Fold), or null in every other posture.
 */
class FoldPostureTracker(
    private val activity: Activity,
    private val onTabletop: (hinge: Rect?) -> Unit,
) {
    private val adapter = WindowInfoTrackerCallbackAdapter(WindowInfoTracker.getOrCreate(activity))
    private var lastHinge: Rect? = null
    private var started = false

    private val listener = Consumer<WindowLayoutInfo> { info ->
        val fold = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
        val hinge = if (
            fold != null &&
            fold.state == FoldingFeature.State.HALF_OPENED &&
            fold.orientation == FoldingFeature.Orientation.HORIZONTAL
        ) Rect(fold.bounds) else null
        if (hinge != lastHinge) {
            lastHinge = hinge
            Log.i(TAG, "Fold posture: ${if (hinge == null) "flat/closed" else "tabletop hinge=$hinge"}")
            onTabletop(hinge)
        }
    }

    fun start() {
        if (started) return
        started = true
        runCatching {
            adapter.addWindowLayoutInfoListener(activity, activity.mainExecutor, listener)
        }.onFailure { Log.w(TAG, "WindowManager posture tracking unavailable", it) }
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { adapter.removeWindowLayoutInfoListener(listener) }
    }

    private companion object {
        const val TAG = "FoldPostureTracker"
    }
}
