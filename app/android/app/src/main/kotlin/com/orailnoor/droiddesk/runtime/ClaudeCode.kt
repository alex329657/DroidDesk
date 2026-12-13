package com.orailnoor.droiddesk.runtime

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.core.app.NotificationCompat
import com.orailnoor.droiddesk.R
import com.orailnoor.droiddesk.service.DroidDeskService
import com.orailnoor.droiddesk.view.DesktopActivity
import kotlin.concurrent.thread

/**
 * Claude Code in one tap. Claude runs in the PRoot Debian container (see the `claude` script in
 * assets/claude); this object starts it from Android: from the "Claude Code" launcher icon, the
 * home-screen card and Claude's own notifications.
 */
object ClaudeCode {
    private const val TAG = "ClaudeCode"
    private const val CHANNEL_ID = "claude_code"
    private const val NOTIFICATION_ID = 2001

    /**
     * Shows Claude Code: starts Linux in Claude mode when it is stopped, brings the screen back
     * when Claude mode is running, and opens Claude in a terminal of a running full desktop.
     */
    fun launch(context: Context) {
        val runtime = LinuxRuntime(context)
        val running = runtime.runningDesktop()
        if (running == null) {
            context.startForegroundService(Intent(context, DroidDeskService::class.java))
        }
        context.startActivity(
            Intent(context, DesktopActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (DesktopActivity.isOpen()) addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                putExtra("startSession", running == null)
                putExtra("mode", "termux")
                // A running full desktop stays as it is; Claude gets a terminal window there.
                putExtra(
                    DesktopActivity.EXTRA_DESKTOP,
                    if (running == "xfce4") "xfce4" else LinuxRuntime.CLAUDE_DESKTOP,
                )
            },
        )
        if (running == "xfce4") thread(name = "open-claude-terminal") { runtime.openClaudeTerminal() }
    }

    /**
     * Requests from Debian through [AndroidAppBridge]'s socket: `url:<link>` opens a link in the
     * Android browser (Claude's login, PRs, docs); `notify:<title>[TAB<text>]` comes from
     * Claude's hooks. The socket reads one line per request.
     * Returns false for anything else.
     */
    fun handleBridgeCommand(context: Context, command: String): Boolean {
        when {
            command.startsWith("url:") -> openUrl(context, command.removePrefix("url:").trim())
            command.startsWith("notify:") -> notify(context, command.removePrefix("notify:").trim())
            else -> return false
        }
        return true
    }

    private fun openUrl(context: Context, url: String) {
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            Log.w(TAG, "Ignoring a non-web link from Linux")
            return
        }
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { Log.w(TAG, "Could not open a link from Linux", it) }
    }

    /** Claude is waiting or finished; only worth a notification when the desktop is not shown. */
    private fun notify(context: Context, text: String) {
        if (DesktopActivity.isVisibleToUser || text.isEmpty()) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Claude Code", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Claude Code is waiting for you or has finished" },
            )
        }
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, LaunchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = text.substringBefore('\t').take(80)
        val body = text.substringAfter('\t', "").take(300)
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_claude_code_notification)
                .setContentTitle(title)
                .setContentText(body.ifEmpty { null })
                .setContentIntent(open)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build(),
        )
    }

    /** Behind the "Claude Code" launcher icon: starts Claude and closes at once. */
    class LaunchActivity : Activity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            launch(this)
            finish()
        }
    }
}
