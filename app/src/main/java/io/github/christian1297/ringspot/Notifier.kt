package io.github.christian1297.ringspot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * Optional notifications (SPEC section 6): off by default, three kinds that can be switched
 * separately in the app and, as separate channels, in the system settings.
 */
object Notifier {
    private const val CH_SWITCHED = "switched"
    private const val CH_NOT_SWITCHED = "not_switched"
    private const val CH_PROBLEMS = "problems"
    private const val ID_EVENT = 1
    private const val ID_PROBLEM = 2

    enum class Problem { LOCATION_OFF }

    // Created again before every notification: cheap, and it updates the channel names after the
    // user changed the language (an existing channel keeps its settings, only the name changes).
    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_SWITCHED, context.getString(R.string.channel_switched), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CH_NOT_SWITCHED, context.getString(R.string.channel_not_switched), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CH_PROBLEMS, context.getString(R.string.channel_problems), NotificationManager.IMPORTANCE_DEFAULT),
        ))
    }

    /** [changed]: the ringer really changed. A rule whose mode was already set is no "switched" notification. */
    fun outcome(context: Context, outcome: Outcome, changed: Boolean) {
        val settings = Store(context).notify
        if (!settings.enabled || !Device.hasNotificationPermission(context)) return
        val text = Texts.outcome(context, outcome) ?: return
        val switched = changed && (outcome is Outcome.Entered || outcome is Outcome.Left ||
            outcome is Outcome.Fallback || outcome is Outcome.ModeChanged)
        val notSwitched = outcome is Outcome.SkippedDoNotDisturb
        when {
            switched && settings.switched -> post(context, CH_SWITCHED, ID_EVENT, text, timeoutMs = 60_000)
            notSwitched && settings.notSwitched -> post(context, CH_NOT_SWITCHED, ID_EVENT, text, timeoutMs = 0)
        }
    }

    fun problem(context: Context, problem: Problem) {
        val settings = Store(context).notify
        if (!settings.enabled || !settings.problems || !Device.hasNotificationPermission(context)) return
        val text = when (problem) {
            Problem.LOCATION_OFF -> context.getString(R.string.problem_location_off)
        }
        post(context, CH_PROBLEMS, ID_PROBLEM, text, timeoutMs = 0)
    }

    /** Removes a problem notification once the problem is gone (places registered again, automation off). */
    fun clearProblem(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ID_PROBLEM)
    }

    private fun post(context: Context, channel: String, id: Int, text: String, timeoutMs: Long) {
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
        if (timeoutMs > 0) builder.setTimeoutAfter(timeoutMs)
        context.getSystemService(NotificationManager::class.java).notify(id, builder.build())
    }
}
